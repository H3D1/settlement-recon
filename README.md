# settlement-recon

A Java 17 reconciliation service that compares internal payment records with bank/provider statements, explains every match, and sends every unexplained difference to a review queue. The design principle is **precision over recall**: a wrong match silently hides a real error, while a human can resolve an exception quickly.

> **Synthetic data only.** The bundled generator creates reproducible synthetic transactions and statements. It is not calibrated to real banks or payment providers.

## Portfolio status

This repository is a learning and portfolio project, not a deployed payment or reconciliation system.
Development was AI-assisted and iterative: I focused my review on the fintech decisions, approved each
implementation phase, and verified behavior through tests and measured synthetic-data runs.

The project now covers the guide's core workflow: deterministic synthetic data, paired-file imports,
ordered matching, exception handling and audit, merchant-partitioned Spring Batch, crash/restart
verification, three measured noise scenarios, and a small operator workbench for demonstrating imports,
runs, and exception review. Swagger remains the API documentation.

The project is a synthetic engineering benchmark, not a production payments system. The default scenario
meets the guide's auto-match, precision, recall, and throughput thresholds; high-noise throughput and
break-classification precision remain below target. See the measurements below.

## Headline metrics

| Metric | Target | Current |
|---|---:|---:|
| Auto-match rate | >= 97% | 98.45% default |
| Precision | >= 99.5% | 99.98% default |
| Recall | >= 97% | 98.67% default |
| Throughput | >= 5,000 lines/sec | 8,746 lines/sec default |
| Break categories handled | >= 6 | 6 reason codes implemented |
| Re-import | unchanged | SHA-256 idempotency |

Auto-match rate is the share of truth-positive statement lines for which every expected transaction link,
and no extra link, was returned. Precision and recall are measured on statement-line/transaction pairs;
expected breaks and exception rows are not matches. This distinction matters in reconciliation: a wrong
pair can hide a payment break, while an exception remains visible for human review.

Measured on PostgreSQL 16/Testcontainers with 100,000 synthetic internal transactions and seed 42. Low:
100.00% auto-match/precision/recall at 6,813 lines/sec. Default: 98.45% auto-match, 99.98% precision,
and 98.67% recall at 8,746 lines/sec. High: 89.19% auto-match, 99.92% precision, and 90.72% recall at
2,486 lines/sec. Four observed default benchmark runs ranged from 5,285 to 8,746 lines/sec. The default synthetic
set's six unexplained-fee cases were all classified correctly.
However, default `MISSING_INTERNAL` and `MISSING_IN_BANK` precision is 18.51% and 28.63%; these excess
classifications remain visible in the confusion matrix. See [the full scenario and break breakdown](docs/metrics.md).

The same isolated PostgreSQL benchmark measured imports separately. For each profile, importing 100,000
internal transactions took 3.1-3.9 seconds; importing about 85,700 statement rows took 2.5-3.6 seconds.
The combined import time ranged from 5.95 to 7.43 seconds. Generation and reconciliation are excluded;
per-profile timings are in [the metrics report](docs/metrics.md).

## Run

```bash
docker compose up --build
mvn -pl generator -am package
java -jar generator/target/generator.jar --n 100000 --seed 42 --out data
curl -F "file=@data/internal.csv" -F "source=INTERNAL" http://localhost:8080/imports
curl -F "file=@data/bank.csv" -F "source=BANK" http://localhost:8080/imports
curl -X POST "http://localhost:8080/reconciliations?bankImportId=<bank-import-id>&internalImportId=<internal-import-id>"
```

Open `http://localhost:8080/` for the workbench, or `/swagger-ui/index.html` for the API docs.

## Demo

The demo script generates 1,000 synthetic transactions with a fresh, printed seed, starts PostgreSQL and
the engine, imports both CSV files, and starts reconciliation in an isolated Compose project on ports 5433
and 8081. The script verifies that the status counts are populated, then prints the reconciliation job ID.
Open the dashboard URL it prints to review the run and exception queue; Swagger is available alongside it:

```powershell
powershell -ExecutionPolicy Bypass -File demo.ps1
```

## Architecture

- `generator/` — deterministic synthetic CSV generator
- `engine/` — Spring Boot REST API, Flyway, Spring JDBC, matching rules
- `eval/` — truth-based metrics report
- `docs/` — measured metrics and architecture diagram

![Settlement reconciliation architecture](docs/architecture.svg)

The [detailed architecture and component relationships](.github/modernize/assessment/engines/facts/architecture-diagram.md)
document the API, batch, matching, persistence, and evaluation paths.

```mermaid
flowchart LR
  G[Deterministic CSV generator] --> I[Idempotent importer]
  I --> DB[(PostgreSQL)]
  DB --> B[Merchant-partitioned Spring Batch]
  B --> M[EXACT -> TOLERANCE -> MANY_TO_ONE -> FUZZY]
  M --> R[Append-only matches]
  M --> E[Exceptions and audit trail]
  R --> V[Truth-based evaluation]
  E --> V
```

## Current implementation

- SHA-256 file imports are idempotent and rows are streamed in batches.
- Generated IDs are namespaced by seed so distinct seed datasets can be imported without primary-key collisions; `--seed` must fit a signed 32-bit integer.
- Malformed CSV rows are preserved in `rejected_row` instead of failing the complete import.
- Matching runs in strict order: EXACT, TOLERANCE, MANY_TO_ONE, then FUZZY.
- MANY_TO_ONE uses settlement IDs or bounded subset matching with a pool limit of 30 transactions.
- Ambiguous or unsupported matches become exception cases rather than guessed matches.
- Spring Batch reconciles 1,000-row chunks through merchant partitions and Spring Batch restart metadata.
- Match records, match items, and exceptions are inserted in chunk-sized batches to reduce database round trips without changing match decisions.
- `match` rows are append-only, and `match_item.internal_txn_id` prevents one transaction from being claimed twice.
- Exception queue entries support reason/status/age filtering and pagination.
- Manual resolutions create append-only MANUAL matches; write-off and rejection remain separate audited status changes.
- The browser workbench uploads paired CSVs, starts reconciliation, filters the exception queue, and records manual-match or write-off actions through the API.
- The workbench restores the latest persisted run after reload and clearly separates its live counts from the static synthetic benchmark results.

## Verification

```bash
mvn -B -pl engine -am verify
```

The engine build passes unit tests for matching, exception classification, manual resolution, and restart safety.
PostgreSQL 16 Testcontainers integration tests passed locally with Docker Desktop: they verify idempotent
imports and rejected rows, repeated-run safety, paired-import isolation, duplicate classification, a 10k
multi-merchant partition run with a correctness/throughput floor and no duplicate transaction claims, and
abrupt-process restart equivalence.
Testcontainers skips these integration tests only when Docker is unavailable.
The status endpoint reports the bank file's statement-line count and scopes match and open-exception counts
to the job's paired imports; partition write counts exclude Spring Batch's aggregate master step.

Run PostgreSQL integration tests explicitly with:

```powershell
mvn -B -pl engine -am -Dtest=ImportServiceIntegrationTest verify
```

## Evaluation

Place truth and engine-output CSVs under:

- `eval/scenarios/low/truth.csv` and `matches.csv`
- `eval/scenarios/default/truth.csv` and `matches.csv`
- `eval/scenarios/high/truth.csv` and `matches.csv`

Truth CSV format: `statement_line_id,internal_txn_id,expected_break`

Match/export CSV format: `statement_line_id,internal_txn_id,rule,actual_break`. Matching-rule
identity is retained so false-positive pairs can be investigated by rule. `UNEXPLAINED_FEE` cases in the
synthetic dataset are positive single-payment lines short by 25 minor units; this narrow benchmark
assumption is not a general-purpose fee detector.

Run:

```powershell
mvn -B -pl eval -am package
powershell -ExecutionPolicy Bypass -File eval/run-eval.ps1
```

Throughput is reported only when real statement-line count and elapsed milliseconds are supplied to `EvalApp`; the harness does not estimate or fabricate a throughput value.

## Restart safety

A partition processor claims a transaction once and retains that claim for the partition lifetime.
If a statement line or chunk is replayed after a crash, the replay cannot create a second match for the
claimed transaction. PostgreSQL remains the final protection through append-only match items and
unique transaction constraints.

The PostgreSQL integration suite also runs a child JVM that exits abruptly during its second chunk,
recovers the stale Spring Batch execution, and verifies that the restarted output matches an uninterrupted
run.

The 10k integration case runs 25 merchant partitions concurrently, compares all expected statement/transaction
pairs, checks that no transaction was claimed twice, and enforces a conservative 500 lines/sec floor. This is
a correctness regression gate, not the headline throughput benchmark.

### Decisions and trade-offs

- **Precision over recall:** strict rules run before fuzzy matching.
- **Append-only matches:** matches and audit events are inserted rather than edited.
- **Bounded subset sum:** many-to-one matching only explores pools of at most 30 transactions and rejects ambiguous pools.
- **Minor units:** all money is `BIGINT`; there are no floating-point amounts.
- **Partitioning:** reconciliation ownership is designed around merchant partitions.
- **Restartability:** Spring Batch metadata and append-only uniqueness prevent a restart from changing final counts.

## API

- `POST /imports`
- `POST /reconciliations?bankImportId=&internalImportId=`
- `GET /reconciliations/{id}`
- `GET /reconciliations/latest`
- `GET /exceptions`
- `POST /exceptions/{id}/resolve`
- `GET /matches/{id}`

OpenAPI is available at `/swagger-ui/index.html`.

## Limitations

- Synthetic data only
- One currency per statement line
- CSV input only; no real bank format parser yet
- Fee logic is simulated and must be configurable for real providers

## Next

- ISO 20022 `camt.053`
- FX and cross-currency settlements
- Multi-bank routing
- Incremental/real-time reconciliation