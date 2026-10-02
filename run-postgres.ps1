param(
    [string]$FirebaseProjectId = $env:FIREBASE_PROJECT_ID,
    [string]$DatabaseHost = 'localhost',
    [ValidateRange(1,65535)][int]$DatabasePort = 5432,
    [ValidatePattern('^[a-zA-Z_][a-zA-Z0-9_]*$')][string]$DatabaseName = 'signmate',
    [ValidatePattern('^[a-zA-Z_][a-zA-Z0-9_]*$')][string]$DatabaseUser = 'signmate',
    [switch]$SeedMockData,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
if ($DatabaseHost -notmatch '^[a-zA-Z0-9.-]+$') { throw 'Use a hostname or IPv4 address for DatabaseHost.' }

# Keep credentials out of command-line arguments, source files and log output.
$names = @('DATABASE_URL','DATABASE_USERNAME','DATABASE_PASSWORD','FIREBASE_PROJECT_ID',
    'SPRING_PROFILES_ACTIVE','SPRING_DATASOURCE_URL','SPRING_DATASOURCE_USERNAME','SPRING_DATASOURCE_PASSWORD',
    'APP_SEED_MOCK_DATA')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name,'Process') }
$securePassword = $null
try {
    if (-not $FirebaseProjectId -and -not $SeedMockData) {
        $frontend = Join-Path (Split-Path $PSScriptRoot) 'AISC2026-SignMate_Frontend'
        foreach ($fileName in @('.env','.env.local')) {
            $file = Join-Path $frontend $fileName
            if (Test-Path -LiteralPath $file) {
                foreach ($line in Get-Content -LiteralPath $file) {
                    if ($line -match '^\s*VITE_FIREBASE_PROJECT_ID\s*=\s*(.+?)\s*$') {
                        $FirebaseProjectId = $Matches[1].Trim().Trim('"').Trim("'")
                    }
                }
            }
        }
    }
    if (-not $FirebaseProjectId -and -not $SeedMockData) {
        throw 'Set FIREBASE_PROJECT_ID or pass -FirebaseProjectId (same project as frontend).'
    }
    if ($FirebaseProjectId) { $env:FIREBASE_PROJECT_ID = $FirebaseProjectId }
    if (-not $env:DATABASE_PASSWORD) {
        $securePassword = Read-Host "Password for PostgreSQL role $DatabaseUser (not the postgres admin password)" -AsSecureString
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        try { $env:DATABASE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    }
    if (-not $env:DATABASE_PASSWORD) { throw 'A PostgreSQL application password is required.' }
    $env:DATABASE_URL = "jdbc:postgresql://${DatabaseHost}:${DatabasePort}/$DatabaseName"
    $env:DATABASE_USERNAME = $DatabaseUser
    $env:SPRING_PROFILES_ACTIVE = 'postgres,dev'
    # Override previously set H2 datasource values for this child process only.
    $env:SPRING_DATASOURCE_URL = $env:DATABASE_URL
    $env:SPRING_DATASOURCE_USERNAME = $DatabaseUser
    $env:SPRING_DATASOURCE_PASSWORD = $env:DATABASE_PASSWORD
    $env:APP_SEED_MOCK_DATA = if ($SeedMockData) { 'true' } else { 'false' }
    if (-not $env:JAVA_HOME) {
        $env:JAVA_HOME = Split-Path (Split-Path (Get-Command java -ErrorAction Stop).Source)
    }
    $mavenArguments = @('-B','-ntp')
    if ($Offline) { $mavenArguments += @('-o', "-Dmaven.repo.local=$(Join-Path $PSScriptRoot '.tools/m2')") }
    $mavenArguments += 'spring-boot:run'
    $arguments = '--spring.profiles.active=postgres,dev --server.address=127.0.0.1'
    if ($SeedMockData) {
        $arguments += ' --app.seed-mock-data=true --server.port=0'
        Write-Host "Seeding PostgreSQL $DatabaseHost/$DatabaseName. Existing data is retained; no H2 data is transferred."
    } else {
        $arguments += ' --app.seed-mock-data=false'
        Write-Host "Starting SignMate with PostgreSQL $DatabaseHost/$DatabaseName."
    }
    $mavenArguments += "-Dspring-boot.run.arguments=$arguments"
    Push-Location $PSScriptRoot
    try {
        & (Join-Path $PSScriptRoot 'invoke-maven.ps1') @mavenArguments
        if ($LASTEXITCODE -ne 0) { throw "PostgreSQL run failed (exit $LASTEXITCODE). Check the preceding connection or migration error." }
    } finally { Pop-Location }
} finally {
    if ($securePassword) { $securePassword.Dispose() }
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name,$saved[$name],'Process') }
}
