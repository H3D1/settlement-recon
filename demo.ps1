$ErrorActionPreference = "Stop"

New-Item -ItemType Directory -Force demo | Out-Null
java -jar generator/target/generator.jar --n 1000 --seed 42 --noise default --out demo
mvn -B -pl engine -am package

docker compose up -d --build postgres engine

$deadline = (Get-Date).AddSeconds(60)
do {
    Start-Sleep -Seconds 2
    try {
        $swagger = Invoke-RestMethod -Uri "http://localhost:8080/v3/api-docs" -TimeoutSec 2
        $ready = $null -ne $swagger
    } catch {
        $ready = $false
    }
} while (-not $ready -and (Get-Date) -lt $deadline)

if (-not $ready) {
    throw "Engine did not become ready on port 8080"
}

$internalJson = curl.exe -fsSL -X POST `
    -F "file=@demo/internal.csv" `
    -F "source=INTERNAL" `
    "http://localhost:8080/imports"
$internal = $internalJson | ConvertFrom-Json
$bankJson = curl.exe -fsSL -X POST `
    -F "file=@demo/bank.csv" `
    -F "source=BANK" `
    "http://localhost:8080/imports"
$bank = $bankJson | ConvertFrom-Json
$jobJson = curl.exe -fsSL -X POST `
    "http://localhost:8080/reconciliations?bankImportId=$($bank.importId)&internalImportId=$($internal.importId)"
$job = $jobJson | ConvertFrom-Json

Write-Host "Internal import: $($internal.importId)"
Write-Host "Bank import: $($bank.importId)"
Write-Host "Reconciliation job: $($job.jobId) ($($job.status))"
Write-Host "Demo API: http://localhost:8080/swagger-ui/index.html"
