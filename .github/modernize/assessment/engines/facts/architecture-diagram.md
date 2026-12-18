# Architecture Diagram

This project is a synthetic-data reconciliation backend. The diagrams show the service workflow and the main Spring component relationships; the Swagger UI documents the API but is not an operator dashboard.

## Application Architecture

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart TD
    subgraph ClientLayer["Client and Data Generation"]
        Generator["Synthetic CSV generator"]
        ApiClient["API client and Swagger UI"]
    end
    subgraph ServiceLayer["Spring Boot Service"]
        RestApi["REST API"]
        Importer["Streaming idempotent importer"]
        BatchJob["Spring Batch job"]
        Matching["Ordered matching rules"]
        Results["Matches and exception cases"]
    end
    subgraph PersistenceLayer["Persistence and Evaluation"]
        Database[("PostgreSQL")]
        Evaluator["Truth-based evaluation"]
        Metrics["Scenario metrics"]
    end

    Generator -->|"internal and bank CSV"| Importer
    ApiClient -->|"uploads and job requests"| RestApi
    RestApi -->|"accepts files"| Importer
    Importer -->|"persists imported rows"| Database
    RestApi -->|"starts paired-import job"| BatchJob
    Database -->|"paged statement rows"| BatchJob
    BatchJob -->|"processes lines"| Matching
    Matching -->|"writes decisions"| Results
    Results -->|"append-only records"| Database
    Generator -->|"ground truth"| Evaluator
    Database -->|"exported decisions"| Evaluator
    Evaluator -->|"calculates"| Metrics
```

### Technology Stack Summary

| Layer | Technology | Version | Purpose |
|---|---|---:|---|
| Language | Java | 17 | Engine, generator, and evaluation harness |
| Application | Spring Boot | 3.5.16 | REST API and dependency injection |
| Batch processing | Spring Batch | 5 | Chunked, merchant-partitioned reconciliation |
| Persistence | PostgreSQL | 16 in verification | Import, match, exception, and batch metadata |
| Schema management | Flyway | Managed by Spring Boot | Versioned relational schema |
| Build and tests | Maven, JUnit 5, Testcontainers | Project-pinned | Multi-module build and PostgreSQL verification |
| API documentation | springdoc OpenAPI | 2.8.16 | Interactive API documentation |

### Data Storage & External Services

PostgreSQL stores uploaded file metadata, internal transactions, statement lines, append-only matches, exception cases, audit events, and Spring Batch execution state. The generator and evaluator are local Maven modules; the service does not depend on external payment providers, message brokers, caches, or live bank connections.

### Key Architectural Decisions

- Require an explicit internal-import and bank-import pair to define each reconciliation boundary.
- Process merchants in bounded parallel partitions; store money as integer minor units and reject ambiguous matches rather than guessing.
- Keep synthetic ground truth separate from engine output so measured metrics can be reproduced.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart LR
    subgraph PresentationLayer["Presentation"]
        cController["ReconController"]
    end
    subgraph ServiceLayer["Services"]
        cImportService["ImportService"]
        cExceptionService["ExceptionService"]
        cReasonClassifier["ExceptionReasonClassifier"]
    end
    subgraph BatchLayer["Batch Processing"]
        cBatchConfig["ReconciliationBatchConfig"]
        cPartitioner["MerchantPartitioner"]
        cReader["Paged statement reader"]
        cProcessor["ReconciliationItemProcessor"]
        cMatcher["MatchCoordinator and rules"]
        cWriter["ReconciliationItemWriter"]
        cMissingBank["MissingBankTasklet"]
    end
    subgraph DataLayer["Data Access"]
        cJdbc["JdbcTemplate"]
    end

    cController -->|"imports and starts jobs"| cImportService
    cController -->|"resolves exceptions"| cExceptionService
    cController -->|"reads status and details"| cJdbc
    cImportService -->|"persists file rows"| cJdbc
    cExceptionService -->|"writes resolutions and audit"| cJdbc
    cBatchConfig -->|"configures"| cPartitioner
    cBatchConfig -->|"configures"| cReader
    cBatchConfig -->|"configures"| cProcessor
    cBatchConfig -->|"configures"| cWriter
    cBatchConfig -->|"runs after partitions"| cMissingBank
    cPartitioner -->|"selects merchant ownership"| cJdbc
    cReader -->|"pages statements"| cJdbc
    cProcessor -->|"evaluates candidates"| cMatcher
    cProcessor -->|"classifies unmatched lines"| cReasonClassifier
    cWriter -->|"persists decisions"| cJdbc
    cMissingBank -->|"records unmatched internal rows"| cJdbc
```

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| ReconController | Presentation | REST controller | Uploads files, starts jobs, and exposes status, match, and exception endpoints |
| ImportService | Services | Service | Hashes, validates, normalizes, and batch-imports CSV rows |
| ExceptionService | Services | Service | Resolves, writes off, or rejects exception cases with audit records |
| ExceptionReasonClassifier | Services | Classifier | Distinguishes amount mismatch from missing internal records |
| ReconciliationBatchConfig | Batch Processing | Configuration | Wires the job, reader, processor, writer, and missing-bank step |
| MerchantPartitioner | Batch Processing | Partitioner | Assigns each merchant's statement work to a partition |
| Paged statement reader | Batch Processing | ItemReader | Reads eligible statement lines by merchant and bank import |
| ReconciliationItemProcessor | Batch Processing | ItemProcessor | Applies matching and exception classification |
| MatchCoordinator and rules | Batch Processing | Domain component | Tries exact, tolerance, many-to-one, then fuzzy matching |
| ReconciliationItemWriter | Batch Processing | ItemWriter | Persists matches, match items, and statement exceptions |
| MissingBankTasklet | Batch Processing | Tasklet | Records unmatched internal transactions for the paired import |
| JdbcTemplate | Data Access | JDBC access | Executes SQL reads and writes against PostgreSQL |
