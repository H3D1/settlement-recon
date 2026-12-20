$ErrorActionPreference = "Stop"

$scenarios = @("low", "default", "high")
$report = @(
    "# Evaluation metrics",
    "",
    "> Synthetic data only. Seed: 42; N: 100000; currency: USD; fee: 0.8% + 10 minor units.",
    "",
    "| Profile | Max delay (days) | Missing in bank | Extra in bank | Duplicate lines | Reference damage | Rounding | Amount mismatch | Unexplained fee |",
    "|---|---:|---:|---:|---:|---:|---:|---:|---:|",
    "| low | 1 | 0.10% | 0.10% | 0.05% | 0.50% | 1.00% | 0.10% | 0.01% |",
    "| default | 3 | 0.50% | 0.30% | 0.20% | 1.00% | 2.00% | 0.30% | 0.02% |",
    "| high | 5 | 1.00% | 0.60% | 0.40% | 3.00% | 5.00% | 1.00% | 0.05% |",
    ""
) -join "`n"
$importRows = @()

foreach ($scenario in $scenarios) {
    $truth = "eval/scenarios/$scenario/truth.csv"
    $matches = "eval/scenarios/$scenario/matches.csv"
    if (-not (Test-Path $truth)) {
        throw "Missing truth file: $truth"
    }
    $scenarioReport = java -jar eval/target/eval.jar `
        --truth $truth `
        --matches $matches `
        --output "eval/scenarios/$scenario/metrics.md" `
        --scenario $scenario `
        --seed 42 `
        --n 100000
    $runtimePath = "eval/scenarios/$scenario/runtime.txt"
    if (Test-Path $runtimePath) {
        $runtime = Get-Content $runtimePath
        $internalRows = ($runtime | Where-Object { $_ -like 'internal_rows=*' }).Split('=')[1]
        $internalImport = ($runtime | Where-Object { $_ -like 'internal_import_elapsed_millis=*' }).Split('=')[1]
        $bankRows = ($runtime | Where-Object { $_ -like 'bank_rows=*' }).Split('=')[1]
        $bankImport = ($runtime | Where-Object { $_ -like 'bank_import_elapsed_millis=*' }).Split('=')[1]
        $lines = ($runtime | Where-Object { $_ -like 'statement_lines=*' }).Split('=')[1]
        $elapsed = ($runtime | Where-Object { $_ -like 'elapsed_millis=*' }).Split('=')[1]
        if ($internalRows -and $internalImport -and $bankRows -and $bankImport) {
            $importRows += "| $scenario | $internalRows | $internalImport | $bankRows | $bankImport | $([long]$internalImport + [long]$bankImport) |"
        }
        $scenarioReport = java -jar eval/target/eval.jar `
            --truth $truth `
            --matches $matches `
            --output "eval/scenarios/$scenario/metrics.md" `
            --scenario $scenario `
            --seed 42 `
            --n 100000 `
            --throughput-lines $lines `
            --elapsed-millis $elapsed
    }
    $scenarioLines = ($scenarioReport -join "`n") -split '\r?\n'
    $report += "`n`n" + (($scenarioLines | Select-Object -Skip 4) -join "`n")
}

if ($importRows.Count -gt 0) {
    $report = $report.Replace(
        "`n`n## Scenario: low",
        "`n`n## Import timing`n`nElapsed milliseconds for importing each generated file; file generation and reconciliation are excluded.`n`n| Profile | Internal rows | Internal import (ms) | Statement rows | Statement import (ms) | Combined import (ms) |`n|---|---:|---:|---:|---:|---:|`n$($importRows -join "`n")`n`n## Scenario: low")
}

$report | Set-Content -Encoding UTF8 docs/metrics.md
