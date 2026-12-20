# Evaluation metrics

> Synthetic data only. Seed: 42; N: 100000

## Scenario: low

Auto-match rate is the share of truth-positive statement lines whose complete transaction associations are correct. Precision and recall are measured over statement-line/transaction pairs; expected breaks and engine exceptions are not counted as matches.

| Metric | Result |
|---|---:|
| True positives | 99876 |
| False positives | 0 |
| False negatives | 0 |
| Auto-match rate | 100.00% |
| Precision | 100.00% |
| Recall | 100.00% |
| Throughput | 6813 lines/sec |

### Break-category summary

| Category | Expected | Engine classified | Correct | Precision | Recall |
|---|---:|---:|---:|---:|---:|
| AMOUNT_MISMATCH | 31 | 31 | 31 | 100.00% | 100.00% |
| DUPLICATE | 50 | 50 | 50 | 100.00% | 100.00% |
| MISSING_INTERNAL | 100 | 100 | 100 | 100.00% | 100.00% |
| MISSING_IN_BANK | 92 | 92 | 92 | 100.00% | 100.00% |
| UNEXPLAINED_FEE | 1 | 1 | 1 | 100.00% | 100.00% |

### Break-classification confusion matrix

Rows are expected outcomes; columns are engine outcomes. `UNCLASSIFIED` means no exception was recorded; `UNEXPECTED` means the engine reported a break where truth expected none.

| Expected \\ Engine | AMOUNT_MISMATCH | DUPLICATE | MISSING_INTERNAL | MISSING_IN_BANK | UNCLASSIFIED | UNEXPLAINED_FEE |
|---|---:|---:|---:|---:|---:|---:|
| AMOUNT_MISMATCH | 31 | 0 | 0 | 0 | 0 | 0 |
| DUPLICATE | 0 | 50 | 0 | 0 | 0 | 0 |
| MISSING_INTERNAL | 0 | 0 | 100 | 0 | 0 | 0 |
| MISSING_IN_BANK | 0 | 0 | 0 | 92 | 0 | 0 |
| UNEXPLAINED_FEE | 0 | 0 | 0 | 0 | 0 | 1 |
