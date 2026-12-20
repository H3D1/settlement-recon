# Evaluation metrics

> Synthetic data only. Seed: 42; N: 100000

## Scenario: default

Auto-match rate is the share of truth-positive statement lines whose complete transaction associations are correct. Precision and recall are measured over statement-line/transaction pairs; expected breaks and engine exceptions are not counted as matches.

| Metric | Result |
|---|---:|
| True positives | 98034 |
| False positives | 22 |
| False negatives | 1325 |
| Auto-match rate | 98.45% |
| Precision | 99.98% |
| Recall | 98.67% |
| Throughput | 8746 lines/sec |

### False-positive pairs by matching rule

| Rule | False positives |
|---|---:|
| MANY_TO_ONE | 22 |

### Break-category summary

| Category | Expected | Engine classified | Correct | Precision | Recall |
|---|---:|---:|---:|---:|---:|
| AMBIGUOUS | 0 | 3 | 0 | 0.00% | N/A |
| AMOUNT_MISMATCH | 110 | 104 | 104 | 100.00% | 94.55% |
| DUPLICATE | 200 | 200 | 200 | 100.00% | 100.00% |
| MISSING_INTERNAL | 300 | 1621 | 300 | 18.51% | 100.00% |
| MISSING_IN_BANK | 525 | 1834 | 525 | 28.63% | 100.00% |
| UNEXPLAINED_FEE | 6 | 6 | 6 | 100.00% | 100.00% |

### Break-classification confusion matrix

Rows are expected outcomes; columns are engine outcomes. `UNCLASSIFIED` means no exception was recorded; `UNEXPECTED` means the engine reported a break where truth expected none.

| Expected \\ Engine | AMBIGUOUS | AMOUNT_MISMATCH | DUPLICATE | MISSING_INTERNAL | MISSING_IN_BANK | UNCLASSIFIED | UNEXPLAINED_FEE |
|---|---:|---:|---:|---:|---:|---:|---:|
| AMOUNT_MISMATCH | 3 | 104 | 0 | 1 | 0 | 2 | 0 |
| DUPLICATE | 0 | 0 | 200 | 0 | 0 | 0 | 0 |
| MISSING_INTERNAL | 0 | 0 | 0 | 300 | 0 | 0 | 0 |
| MISSING_IN_BANK | 0 | 0 | 0 | 0 | 525 | 0 | 0 |
| UNEXPECTED | 0 | 0 | 0 | 1320 | 1309 | 0 | 0 |
| UNEXPLAINED_FEE | 0 | 0 | 0 | 0 | 0 | 0 | 6 |
