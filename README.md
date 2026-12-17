# settlement-recon

A Java 17 reconciliation service that compares internal payment records with bank/provider statements, explains every match, and sends every unexplained difference to a review queue. The design principle is **precision over recall**: a wrong match silently hides a real error, while a human can resolve an exception quickly.

> **Synthetic data only.** The bundled generator creates reproducible synthetic transactions and statements. It is not calibrated to real banks or payment providers.

## Portfolio status

This repository is a learning and portfolio project, not a deployed payment or reconciliation system.
The implementation and current documentation were developed in two focused stages:

- **Day 1:** Java/Spring reconciliation core, data model, matching rules, Spring Batch, REST API, exception workflow, and audit records.
- **Day 2:** Evaluation calculator, restart-safety tests, and PostgreSQL 16 Testcontainers integration tests.

The project is presented as a synthetic, measured engineering benchmark rather than a production payments
system. The remaining portfolio work is a demonstrator and architecture image, while the full 100k
low/default/high scenario exports are already recorded in `docs/metrics.md`.

## Headline metrics

| Metric | Target | Current |
|---|---:|---:|
| Auto-match rate | >= 97% | 98.54% default |
| Precision | >= 99.5% | 98.54% default |
| Recall | >= 97% | 98.54% default |
| Throughput | >= 5,000 lines/sec | 1776 lines/sec default |
| Break categories handled | >= 6 | 5 reason codes implemented |
| Re-import | unchanged | SHA-256 idempotency |

Measured on PostgreSQL 16/Testcontainers with 100,000 synthetic internal transactions and seed 42. Low:
99.97% auto-match/precision/recall at 1978 lines/sec. Default: 98.54% at 1776 lines/sec. High: 90.57%
at 1904 lines/sec. Duplicate-break classification is 100% across these scenarios; amount-mismatch
classification ranges from 94.79% to 100.00%. See [the full scenario and break breakdown](docs/metrics.md).
Precision, throughput, and remaining classification gaps are reported rather than hidden.

## Run

```bash
docker compose up --build
mvn -pl generator -am package
java -jar generator/target/generator.jar --n 100000 --seed 42 --out data
curl -F "file=@data/internal.csv" -F "source=INTERNAL" http://localhost:8080/imports
curl -F "file=@data/bank.csv" -F "source=BANK" http://localhost:8080/imports
curl -X POST "http://localhost:8080/reconciliations?bankImportId=<bank-import-id>&internalImportId=<internal-import-id>"
```

## Demo

The demo script generates 1,000 synthetic transactions, starts PostgreSQL and the engine, imports both
CSV files, and starts reconciliation:

```powershell
powershell -ExecutionPolicy Bypass -File demo.ps1
```

## Architecture

- `generator/` — deterministic synthetic CSV generator
- `engine/` — Spring Boot REST API, Flyway, Spring JDBC, matching rules
- `eval/` — truth-based metrics report
- `docs/` — generated metrics and project diagrams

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
- Malformed CSV rows are preserved in `rejected_row` instead of failing the complete import.
- Matching runs in strict order: EXACT, TOLERANCE, MANY_TO_ONE, then FUZZY.
- MANY_TO_ONE uses settlement IDs or bounded subset matching with a pool limit of 30 transactions.
- Ambiguous or unsupported matches become exception cases rather than guessed matches.
- Spring Batch reconciles 1,000-row chunks through merchant partitions and Spring Batch restart metadata.
- `match` rows are append-only, and `match_item.internal_txn_id` prevents one transaction from being claimed twice.
- Exception queue entries support reason/status/age filtering and pagination.
- Manual resolutions create append-only MANUAL matches; write-off and rejection remain separate audited status changes.

## Verification

```bash
mvn -B -pl engine -am verify
```

The engine build passes unit tests for matching, exception classification, manual resolution, and restart safety.
PostgreSQL 16 Testcontainers integration tests passed locally with Docker Desktop: one verifies idempotent
imports and rejected rows; one verifies that a repeated reconciliation batch produces the same match count.
Testcontainers skips these integration tests only when Docker is unavailable.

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

Match/export CSV format: `statement_line_id,internal_txn_id,actual_break`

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