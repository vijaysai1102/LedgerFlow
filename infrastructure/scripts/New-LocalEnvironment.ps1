<#
.SYNOPSIS
Creates .env from .env.example with random secrets. It never overwrites an existing file.
#>
[CmdletBinding()]
param(
    [string]$DemoPassword = 'LedgerFlow-demo-1'
)

$ErrorActionPreference = 'Stop'
$SecretByteCount = 32
$repositoryRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$templatePath = Join-Path $repositoryRoot '.env.example'
$environmentPath = Join-Path $repositoryRoot '.env'

if (Test-Path -LiteralPath $environmentPath) {
    Write-Output "$environmentPath already exists. Nothing was changed."
    return
}

function New-HexSecret {
    $bytes = [byte[]]::new($SecretByteCount)
    $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

$lines = Get-Content -LiteralPath $templatePath | ForEach-Object {
    if ($_ -eq 'DEMO_PASSWORD=change-me') { "DEMO_PASSWORD=$DemoPassword" }
    elseif ($_ -match '^(?<name>[A-Z_]+)=change-me$') { "$($Matches.name)=$(New-HexSecret)" }
    else { $_ }
}
[System.IO.File]::WriteAllLines($environmentPath, [string[]]$lines)
Write-Output "Created $environmentPath"
