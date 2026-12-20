# Evaluation metrics

> Synthetic data only. Seed: 42; N: 100000; currency: USD; fee: 0.8% + 10 minor units.

| Profile | Max delay (days) | Missing in bank | Extra in bank | Duplicate lines | Reference damage | Rounding | Amount mismatch | Unexplained fee |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| low | 1 | 0.10% | 0.10% | 0.05% | 0.50% | 1.00% | 0.10% | 0.01% |
| default | 3 | 0.50% | 0.30% | 0.20% | 1.00% | 2.00% | 0.30% | 0.02% |
| high | 5 | 1.00% | 0.60% | 0.40% | 3.00% | 5.00% | 1.00% | 0.05% |


## Import timing

Elapsed milliseconds for importing each generated file; file generation and reconciliation are excluded.

| Profile | Internal rows | Internal import (ms) | Statement rows | Statement import (ms) | Combined import (ms) |
|---|---:|---:|---:|---:|---:|
| low | 100000 | 3881 | 85759 | 3548 | 7429 |
| default | 100000 | 3463 | 85728 | 2488 | 5951 |
| high | 100000 | 3144 | 85789 | 2854 | 5998 |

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
| Throughput | 2486 lines/sec |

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
