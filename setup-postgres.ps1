param(
    [string]$DatabaseHost = 'localhost',
    [ValidateRange(1,65535)][int]$DatabasePort = 5432,
    [string]$AdminUser = 'postgres',
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin'
)
$ErrorActionPreference = 'Stop'
$psql = Join-Path $PostgresBin 'psql.exe'
if (-not (Test-Path -LiteralPath $psql)) {
    $psql = (Get-Command psql -ErrorAction Stop).Source
}
Write-Host 'Enter the existing PostgreSQL administrator password at the psql prompt.'
Write-Host 'If the signmate role is new, you will also choose its separate application password.'
& $psql -X -W -h $DatabaseHost -p $DatabasePort -U $AdminUser -d postgres -f (Join-Path $PSScriptRoot 'scripts/setup-postgres.sql')
if ($LASTEXITCODE -ne 0) { throw "PostgreSQL setup failed (exit $LASTEXITCODE)." }
Write-Host 'Next: run .\run-postgres.ps1 -SeedMockData to create tables and load fixtures.'

