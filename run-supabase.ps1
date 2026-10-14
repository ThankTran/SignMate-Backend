param(
    [ValidatePattern('^[a-zA-Z0-9.-]+\.pooler\.supabase\.com$')][string]$DatabaseHost = 'aws-0-ap-south-1.pooler.supabase.com',
    [ValidatePattern('^postgres\.[a-zA-Z0-9]+$')][string]$DatabaseUser = 'postgres.jyfezfqeskisjsvbovnu',
    [ValidateRange(1,65535)][int]$ServerPort = 8080,
    [switch]$UseEnvironmentPassword
)
$ErrorActionPreference = 'Stop'
$values = @{
    DATABASE_URL = "jdbc:postgresql://${DatabaseHost}:5432/postgres?sslmode=require"
    DATABASE_USERNAME = $DatabaseUser
    SPRING_PROFILES_ACTIVE = 'postgres,prod'
    # This shared database was imported from local/dev, where V2 was applied.
    # Resolve the original file for checksum validation; Flyway will not rerun it.
    SPRING_FLYWAY_LOCATIONS = 'classpath:db/migration,classpath:db/seed'
    CORS_ALLOWED_ORIGINS = 'http://localhost:5173,http://127.0.0.1:5173'
    APP_SEED_MOCK_DATA = 'false'
    SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE = '3'
    SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE = '0'
    LOGGING_FILE_NAME = (Join-Path $PSScriptRoot 'target/supabase-startup.log')
}
$names = @($values.Keys) + @('DATABASE_PASSWORD','SPRING_DATASOURCE_URL','SPRING_DATASOURCE_USERNAME','SPRING_DATASOURCE_PASSWORD','PGPASSWORD','PGSSLMODE','PGCONNECT_TIMEOUT','PGOPTIONS')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
$secret = $null
try {
    # A terminal may still contain the LOCAL database password. Require explicit
    # opt-in before reusing it for Supabase.
    if (-not $UseEnvironmentPassword) {
        Write-Host 'Enter the Supabase database password in the PowerShell credential prompt.'
        $credential = Get-Credential -UserName $DatabaseUser -Message 'SignMate: enter the Supabase DATABASE password that worked with psql.'
        if ($null -eq $credential) { throw 'Password entry was cancelled.' }
        $secret = $credential.Password
        $env:DATABASE_PASSWORD = $credential.GetNetworkCredential().Password
        $credential = $null
    }
    if (-not $env:DATABASE_PASSWORD) { throw 'Supabase database password is required. Run without -UseEnvironmentPassword to enter it securely.' }
    $psql = Join-Path $env:ProgramFiles 'PostgreSQL/18/bin/psql.exe'
    if (-not (Test-Path -LiteralPath $psql)) {
        $installedPsql = Get-Command psql -ErrorAction SilentlyContinue
        $psql = if ($installedPsql) { $installedPsql.Source } else { $null }
    }
    if ($psql) {
        $env:PGPASSWORD = $env:DATABASE_PASSWORD
        $env:PGSSLMODE = 'require'
        $env:PGCONNECT_TIMEOUT = '15'
        $env:PGOPTIONS = '-c default_transaction_read_only=on'
        Write-Host 'Checking the entered password with psql before starting Java...'
        & $psql -X -w -h $DatabaseHost -p 5432 -U $DatabaseUser -d postgres -v ON_ERROR_STOP=1 -P pager=off -c 'SELECT current_database() AS database, current_user AS role;'
        if ($LASTEXITCODE -ne 0) {
            throw 'Supabase connection check failed before Java started. If psql reports 28P01/password authentication failed, re-enter the same raw database password that worked for migration. No database data was changed.'
        }
        foreach ($name in @('PGPASSWORD','PGSSLMODE','PGCONNECT_TIMEOUT','PGOPTIONS')) {
            [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process')
        }
        Write-Host 'psql authentication succeeded. Starting Java with the same password.'
    }
    foreach ($name in $values.Keys) { [Environment]::SetEnvironmentVariable($name, $values[$name], 'Process') }
    $env:SPRING_DATASOURCE_URL = $env:DATABASE_URL
    $env:SPRING_DATASOURCE_USERNAME = $DatabaseUser
    $env:SPRING_DATASOURCE_PASSWORD = $env:DATABASE_PASSWORD
    Write-Host "Starting local backend with shared Supabase database at $DatabaseHost."
    Write-Host "Application log: $($values.LOGGING_FILE_NAME)"
    & (Join-Path $PSScriptRoot 'invoke-maven.ps1') '-B' '-ntp' 'spring-boot:run' "-Dspring-boot.run.arguments=--spring.profiles.active=postgres,prod --server.address=127.0.0.1 --server.port=$ServerPort --app.seed-mock-data=false"
} finally {
    if ($secret) { $secret.Dispose() }
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
