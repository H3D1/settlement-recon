$ErrorActionPreference = "Stop"
$env:RECON_DB_PORT = "5433"
$env:RECON_ENGINE_PORT = "8081"
$apiBase = "http://localhost:$env:RECON_ENGINE_PORT"

mvn -B -pl generator,engine -am package
if ($LASTEXITCODE -ne 0) {
    throw "Engine build or tests failed"
}

New-Item -ItemType Directory -Force demo | Out-Null
$seed = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
java -jar generator/target/generator.jar --n 1000 --seed $seed --noise default --out demo
if ($LASTEXITCODE -ne 0) {
    throw "Synthetic data generation failed"
}

docker compose -p settlement-recon-demo up -d --build postgres engine
if ($LASTEXITCODE -ne 0) {
    throw "Could not start the isolated demo services"
}

$deadline = (Get-Date).AddSeconds(60)
do {
    Start-Sleep -Seconds 2
    try {
        $swagger = Invoke-RestMethod -Uri "$apiBase/v3/api-docs" -TimeoutSec 2
        $ready = $null -ne $swagger
    } catch {
        $ready = $false
    }
} while (-not $ready -and (Get-Date) -lt $deadline)

if (-not $ready) {
    throw "Engine did not become ready at $apiBase"
}

$internalJson = curl.exe -fsSL -X POST `
    -F "file=@demo/internal.csv" `
    -F "source=INTERNAL" `
    "$apiBase/imports"
if ($LASTEXITCODE -ne 0) {
    throw "Internal file upload failed"
}
$internal = $internalJson | ConvertFrom-Json
if (-not $internal.importId) {
    throw "Internal upload response did not contain an importId"
}

$bankJson = curl.exe -fsSL -X POST `
    -F "file=@demo/bank.csv" `
    -F "source=BANK" `
    "$apiBase/imports"
if ($LASTEXITCODE -ne 0) {
    throw "Bank file upload failed"
}
$bank = $bankJson | ConvertFrom-Json
if (-not $bank.importId) {
    throw "Bank upload response did not contain an importId"
}

$jobJson = curl.exe -fsSL -X POST `
    "$apiBase/reconciliations?bankImportId=$($bank.importId)&internalImportId=$($internal.importId)"
if ($LASTEXITCODE -ne 0) {
    throw "Reconciliation request failed"
}
$job = $jobJson | ConvertFrom-Json
if (-not $job.jobId -or $job.status -ne "COMPLETED") {
    throw "Reconciliation did not complete successfully: $jobJson"
}

$statusJson = curl.exe -fsSL "$apiBase/reconciliations/$($job.jobId)"
if ($LASTEXITCODE -ne 0) {
    throw "Could not retrieve reconciliation status"
}
$status = $statusJson | ConvertFrom-Json
if ($status.status -ne "COMPLETED" -or $status.statementLines -lt 1 -or
    $status.matches -lt 1 -or $status.written -lt 1) {
    throw "Reconciliation status counts were not populated: $statusJson"
}

Write-Host "Generator seed: $seed"
Write-Host "Internal import: $($internal.importId)"
Write-Host "Bank import: $($bank.importId)"
Write-Host "Reconciliation job: $($job.jobId) ($($job.status))"
Write-Host "Status counts: $($status.statementLines) statement lines, $($status.matches) matches, $($status.exceptions) open exceptions, $($status.written) writes"
Write-Host "Demo dashboard: $apiBase/"
Write-Host "Demo API: $apiBase/swagger-ui/index.html"
