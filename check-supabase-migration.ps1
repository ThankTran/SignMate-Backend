param([string]$LocalUser = 'signmate')
$ErrorActionPreference = 'Stop'
$psql = Join-Path $env:ProgramFiles 'PostgreSQL/18/bin/psql.exe'
if (-not (Test-Path -LiteralPath $psql)) { $psql = (Get-Command psql -ErrorAction Stop).Source }
$query = @'
SELECT current_database() AS database, current_user AS role,
       current_setting('server_version') AS postgres_version;
SELECT table_schema, count(*) AS table_count
FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
GROUP BY table_schema;
SELECT to_regclass('public.app_users') AS accounts_table,
       to_regclass('public.flyway_schema_history') AS migrations_table;
'@
$names = @('PGPASSWORD', 'PGSSLMODE', 'PGOPTIONS')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
try {
    # Always prompt separately: local and Supabase passwords may differ.
    $env:PGPASSWORD = $null
    $env:PGOPTIONS = '-c default_transaction_read_only=on'
    $env:PGSSLMODE = 'prefer'
    Write-Host 'LOCAL PostgreSQL: enter your local database role password.'
    & $psql -X -W -h localhost -p 5432 -U $LocalUser -d signmate -v ON_ERROR_STOP=1 -P pager=off -c $query
    if ($LASTEXITCODE -ne 0) { throw 'Local check failed. No data was changed.' }
    $env:PGSSLMODE = 'require'
    Write-Host 'SUPABASE: enter the database password created in Supabase.'
    & $psql -X -W -h aws-0-ap-south-1.pooler.supabase.com -p 5432 -U postgres.jyfezfqeskisjsvbovnu -d postgres -v ON_ERROR_STOP=1 -P pager=off -c $query
    if ($LASTEXITCODE -ne 0) { throw 'Supabase check failed. No data was changed.' }
    Write-Host 'Read-only checks complete. No data was migrated or changed.'
} finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
