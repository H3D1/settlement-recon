# Evaluation metrics



> Synthetic data only. Seed: 42; N: 100000; currency: USD; fee: 0.8% + 10 minor units.



| Profile | Max delay (days) | Missing in bank | Extra in bank | Duplicate lines | Reference damage | Rounding | Amount mismatch |

|---|---:|---:|---:|---:|---:|---:|---:|

| low | 1 | 0.10% | 0.10% | 0.05% | 0.50% | 1.00% | 0.10% |

| default | 3 | 0.50% | 0.30% | 0.20% | 1.00% | 2.00% | 0.30% |

| high | 5 | 1.00% | 0.60% | 0.40% | 3.00% | 5.00% | 1.00% |



## Scenario: low

| Metric | Result |
|---|---:|
| True positives | 99972 |
| False positives | 28 |
| False negatives | 28 |
| Auto-match rate | 99.97% |
| Precision | 99.97% |
| Recall | 99.97% |
| Throughput | 1978 lines/sec |

| Break category | Correct | Total | Accuracy |
|---|---:|---:|---:|
| AMOUNT_MISMATCH | 28 | 28 | 100.00% |
| DUPLICATE | 50 | 50 | 100.00% |
| MISSING_INTERNAL | 100 | 100 | 100.00% |
| MISSING_IN_BANK | 96 | 96 | 100.00% |

## Scenario: default

| Metric | Result |
|---|---:|
| True positives | 98542 |
| False positives | 1458 |
| False negatives | 1458 |
| Auto-match rate | 98.54% |
| Precision | 98.54% |
| Recall | 98.54% |
| Throughput | 1776 lines/sec |

| Break category | Correct | Total | Accuracy |
|---|---:|---:|---:|
| AMOUNT_MISMATCH | 91 | 96 | 94.79% |
| DUPLICATE | 200 | 200 | 100.00% |
| MISSING_INTERNAL | 300 | 300 | 100.00% |
| MISSING_IN_BANK | 482 | 482 | 100.00% |

## Scenario: high

| Metric | Result |
|---|---:|
| True positives | 90565 |
| False positives | 9435 |
| False negatives | 9435 |
| Auto-match rate | 90.57% |
| Precision | 90.57% |
| Recall | 90.57% |
| Throughput | 1904 lines/sec |

| Break category | Correct | Total | Accuracy |
|---|---:|---:|---:|
| AMOUNT_MISMATCH | 319 | 334 | 95.51% |
| DUPLICATE | 400 | 400 | 100.00% |
| MISSING_INTERNAL | 600 | 600 | 100.00% |
| MISSING_IN_BANK | 1013 | 1013 | 100.00% |
