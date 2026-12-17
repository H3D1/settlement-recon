$ErrorActionPreference = "Stop"

$scenarios = @("low", "default", "high")
$reports = @("# Evaluation metrics", "", "> Synthetic data only.", "")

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
    $reports += $scenarioReport
}

$reports -join "`n`n" | Set-Content -Encoding UTF8 docs/metrics.md
