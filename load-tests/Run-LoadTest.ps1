<#
.SYNOPSIS
Runs the k6 workload at several concurrency levels against the running Compose stack.
After each level it records database query times and checks that the ledger still balances.
#>
[CmdletBinding()]
param(
    [int[]]$VirtualUsers = @(10, 25, 50),
    [string]$Duration = '20s',
    [Parameter(Mandatory)][string]$Label,
    # For warm-up runs only. The check reads the whole ledger, which takes about a minute with a million entries.
    [switch]$SkipLedgerCheck
)

$ErrorActionPreference = 'Stop'
$K6Image = 'grafana/k6:latest'
$repositoryRoot = Split-Path -Parent $PSScriptRoot
$settings = @{}
Get-Content -LiteralPath (Join-Path $repositoryRoot '.env') | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    $settings[$name] = $value
}
$bankingPort = if ($settings.BANKING_PORT) { $settings.BANKING_PORT } else { 18080 }
$api = "http://localhost:$bankingPort/api/v1"

function Invoke-Sql([string]$Sql) {
    $result = $Sql | docker compose exec -T postgres psql -U postgres -d ledgerflow_banking -v ON_ERROR_STOP=1 -qAt
    if ($LASTEXITCODE -ne 0) { throw 'psql failed' }
    return $result
}

function Get-Reconciliation {
    $credentials = @{ email = 'auditor@ledgerflow.test'; password = $settings.DEMO_PASSWORD } | ConvertTo-Json
    $session = Invoke-RestMethod -Method Post -Uri "$api/auth/login" -ContentType 'application/json' -Body $credentials
    return Invoke-RestMethod -Uri "$api/audit/reconciliation" -Headers @{ Authorization = "Bearer $($session.accessToken)" }
}

$QueryTimesSql = @'
SELECT coalesce(json_agg(q), '[]') FROM (
    SELECT calls, round(mean_exec_time::numeric, 3) AS "meanMs", round(total_exec_time::numeric) AS "totalMs",
           left(regexp_replace(query, '\s+', ' ', 'g'), 110) AS query
    FROM pg_stat_statements s JOIN pg_roles r ON r.oid = s.userid
    WHERE r.rolname = 'ledgerflow_banking' ORDER BY total_exec_time DESC LIMIT 6) q
'@

$runs = foreach ($count in $VirtualUsers) {
    Invoke-Sql 'SELECT pg_stat_statements_reset()' | Out-Null
    $output = docker run --rm --memory 256m --network ledgerflow_default -v "${PSScriptRoot}:/scripts:ro" `
        -e "VUS=$count" -e "DURATION=$Duration" $K6Image run --quiet --log-output=none /scripts/banking.js
    $k6ExitCode = $LASTEXITCODE
    $summaryLine = $output | Where-Object { $_ -like '{"vus"*' } | Select-Object -Last 1
    if (-not $summaryLine) { throw "k6 produced no summary (exit code $k6ExitCode): $output" }
    $queries = (Invoke-Sql $QueryTimesSql) -join '' | ConvertFrom-Json
    $ledger = if ($SkipLedgerCheck) { $null } else { Get-Reconciliation }
    [pscustomobject]@{
        load = $summaryLine | ConvertFrom-Json; thresholdsPassed = $k6ExitCode -eq 0; slowestQueries = $queries
        ledgerBalanced = $ledger.balanced; ledgerTransactions = $ledger.transactionCount
    }
}

$resultPath = Join-Path $PSScriptRoot "results/$Label.json"
[pscustomobject]@{ label = $Label; measuredAt = (Get-Date).ToUniversalTime().ToString('o'); runs = @($runs) } |
    ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $resultPath

$runs | ForEach-Object {
    $run = $_
    $run.load.endpoints | ForEach-Object {
        [pscustomobject]@{
            VUs = $run.load.vus; 'Total req/s' = [math]::Round($run.load.requestsPerSecond, 1); Endpoint = $_.endpoint
            Requests = $_.requests; 'Avg ms' = [math]::Round($_.averageMs, 1); 'p95 ms' = [math]::Round($_.p95Ms, 1)
            'Error rate' = $_.errorRate; 'Ledger balanced' = $run.ledgerBalanced
        }
    }
} | Format-Table -AutoSize
if ($runs.ledgerBalanced -contains $false) { throw 'The ledger does not balance.' }
