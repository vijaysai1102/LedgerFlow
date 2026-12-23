<#
.SYNOPSIS
Runs EXPLAIN ANALYZE several times for a short and a very long history and prints the median times.
#>
[CmdletBinding()]
param(
    [ValidateSet('original', 'optimized')][string]$Query = 'optimized',
    [ValidateRange(1, 50)][int]$Repetitions = 5,
    [string]$PlanDirectory
)

$ErrorActionPreference = 'Stop'
$queryText = Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot "sql/history-$Query.sql")
# A customer with less than one page of history is the worst case for the original query.
$newCustomer = "SELECT email FROM users WHERE email LIKE 'load-%' ORDER BY created_at DESC LIMIT 1" |
    docker compose exec -T postgres psql -U postgres -d ledgerflow_performance -qAt
if (-not $newCustomer) { throw 'Run Run-LoadTest.ps1 first: it creates the new customers measured here.' }
$viewers = [ordered]@{ 'new customer' = $newCustomer; 'typical customer' = 'perf-1000@example.test'; 'customer with long history' = 'perf-1@example.test' }

function Get-Median([double[]]$Values) { ($Values | Sort-Object)[[math]::Floor($Values.Count / 2)] }

foreach ($viewer in $viewers.GetEnumerator()) {
    # One extra run first, so every measured run finds the same warm cache.
    $output = ($queryText * ($Repetitions + 1)) |
        docker compose exec -T postgres psql -U postgres -d ledgerflow_performance -v ON_ERROR_STOP=1 -v "email=$($viewer.Value)" -qAt
    if ($LASTEXITCODE -ne 0) { throw 'psql failed' }
    $times = @($output | Select-String '^Execution Time: ([\d.]+) ms' | ForEach-Object { [double]$_.Matches[0].Groups[1].Value })
    $measured = $times | Select-Object -Skip 2
    [pscustomobject]@{
        Query = $Query; Viewer = $viewer.Key
        PageMedianMs = Get-Median @(for ($i = 0; $i -lt $measured.Count; $i += 2) { $measured[$i] })
        CountMedianMs = Get-Median @(for ($i = 1; $i -lt $measured.Count; $i += 2) { $measured[$i] })
    }
    if ($PlanDirectory) {
        $lastRun = $output | Select-Object -Last ($output.Count / ($Repetitions + 1))
        Set-Content -LiteralPath (Join-Path $PlanDirectory "$Query-$($viewer.Key -replace ' ', '-').txt") -Value $lastRun
    }
}
