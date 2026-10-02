param([switch]$Offline)
$ErrorActionPreference = 'Stop'
$databaseFile = Join-Path $PSScriptRoot 'data/signmate.mv.db'
if (-not (Test-Path -LiteralPath $databaseFile)) {
    throw 'Database not found. Run run-local.ps1 once to initialize it, then stop the backend and run this script.'
}
try {
    $probe = [System.IO.File]::Open($databaseFile, [System.IO.FileMode]::Open,
        [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
    $probe.Dispose()
} catch {
    throw 'Database is busy or inaccessible. Stop the backend with Ctrl+C and Disconnect H2 Console, then retry. No data has been changed.'
}
$backupDirectory = Join-Path $PSScriptRoot '.tools/backups'
New-Item -ItemType Directory -Path $backupDirectory -Force | Out-Null
$backupFile = Join-Path $backupDirectory ('signmate-before-mock-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.mv.db')
Copy-Item -LiteralPath $databaseFile -Destination $backupFile
Write-Host "Database backup: $backupFile"
if (-not $env:JAVA_HOME) {
    $javaPath = (Get-Command java -ErrorAction Stop).Source
    $env:JAVA_HOME = Split-Path (Split-Path $javaPath)
}
$mavenArguments = @('-B', '-ntp')
if ($Offline) {
    $mavenArguments += @('-o', "-Dmaven.repo.local=$(Join-Path $PSScriptRoot '.tools/m2')")
}
$mavenArguments += @('spring-boot:run',
    '-Dspring-boot.run.arguments=--spring.profiles.active=local --app.seed-mock-data=true --server.address=127.0.0.1 --server.port=0 --spring.datasource.url=jdbc:h2:file:./data/signmate;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;IFEXISTS=TRUE --spring.datasource.username=sa --spring.datasource.password=')
Push-Location $PSScriptRoot
try {
    & (Join-Path $PSScriptRoot 'invoke-maven.ps1') @mavenArguments
    if ($LASTEXITCODE -ne 0) { throw "Mock-data seed failed (exit $LASTEXITCODE). Backup: $backupFile" }
    Write-Host 'Done. Reconnect H2 Console to inspect the tables, or start run-local.ps1.'
} finally { Pop-Location }
