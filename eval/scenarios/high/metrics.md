# Evaluation metrics

> Synthetic data only. Seed: 42; N: 100000

## Scenario: high

Auto-match rate is the share of truth-positive statement lines whose complete transaction associations are correct. Precision and recall are measured over statement-line/transaction pairs; expected breaks and engine exceptions are not counted as matches.

| Metric | Result |
|---|---:|
| True positives | 89433 |
| False positives | 68 |
| False negatives | 9152 |
| Auto-match rate | 89.19% |
| Precision | 99.92% |
| Recall | 90.72% |
| Throughput | 2570 lines/sec |

### False-positive pairs by matching rule

| Rule | False positives |
|---|---:|
| MANY_TO_ONE | 68 |

### Break-category summary

| Category | Expected | Engine classified | Correct | Precision | Recall |
|---|---:|---:|---:|---:|---:|
| AMBIGUOUS | 0 | 13 | 0 | 0.00% | N/A |
| AMOUNT_MISMATCH | 350 | 330 | 330 | 100.00% | 94.29% |
| DUPLICATE | 400 | 400 | 400 | 100.00% | 100.00% |
| MISSING_INTERNAL | 600 | 9719 | 600 | 6.17% | 100.00% |
| MISSING_IN_BANK | 1049 | 10154 | 1049 | 10.33% | 100.00% |
| UNEXPLAINED_FEE | 16 | 15 | 15 | 100.00% | 93.75% |

### Break-classification confusion matrix

Rows are expected outcomes; columns are engine outcomes. `UNCLASSIFIED` means no exception was recorded; `UNEXPECTED` means the engine reported a break where truth expected none.

| Expected \\ Engine | AMBIGUOUS | AMOUNT_MISMATCH | DUPLICATE | MISSING_INTERNAL | MISSING_IN_BANK | UNCLASSIFIED | UNEXPLAINED_FEE |
|---|---:|---:|---:|---:|---:|---:|---:|
| AMOUNT_MISMATCH | 10 | 330 | 0 | 3 | 0 | 7 | 0 |
| DUPLICATE | 0 | 0 | 400 | 0 | 0 | 0 | 0 |
| MISSING_INTERNAL | 0 | 0 | 0 | 600 | 0 | 0 | 0 |
| MISSING_IN_BANK | 0 | 0 | 0 | 0 | 1049 | 0 | 0 |
| UNEXPECTED | 2 | 0 | 0 | 9116 | 9105 | 0 | 0 |
| UNEXPLAINED_FEE | 1 | 0 | 0 | 0 | 0 | 0 | 15 |
