param([string]$FirebaseProjectId = $env:FIREBASE_PROJECT_ID)
$ErrorActionPreference = 'Stop'

# An embedded H2 database can only be opened by one process. Do not launch
# another JVM against the same file when an earlier backend is still running.
$databaseFile = Join-Path $PSScriptRoot 'data/signmate.mv.db'
if (Test-Path -LiteralPath $databaseFile) {
    $databaseLocked = $false
    try {
        $probe = [System.IO.File]::Open(
            $databaseFile,
            [System.IO.FileMode]::Open,
            [System.IO.FileAccess]::ReadWrite,
            [System.IO.FileShare]::None)
        $probe.Dispose()
    } catch {
        $cause = $_.Exception.GetBaseException()
        $windowsError = $cause.HResult -band 0xFFFF
        if ($cause -is [System.IO.IOException] -and $windowsError -in @(32, 33)) {
            $databaseLocked = $true
        } else {
            throw
        }
    }
    if ($databaseLocked) {
        $backendPort = if ($env:PORT) { $env:PORT } else { '8080' }
        $backendUrl = "http://localhost:$backendPort"
        $health = $null
        try {
            $health = Invoke-RestMethod -Uri "$backendUrl/actuator/health" -TimeoutSec 3
        } catch {
            # The lock can also belong to an IDE database connection or a
            # backend that is still starting; never delete the database.
        }
        if ($health.status -eq 'UP') {
            Write-Host "Database is already in use; the API at $backendUrl reports UP."
            Write-Host 'Use the running backend. No additional instance was started.'
            Write-Host 'To restart or apply configuration changes, stop the earlier backend with Ctrl+C, then rerun this script.'
            return
        }
        throw "Database is already in use: $databaseFile. Stop the earlier backend (Ctrl+C) or disconnect the IDE database viewer, then retry. Do not delete the database."
    }
}

if (-not $FirebaseProjectId) {
    $frontend = Join-Path (Split-Path $PSScriptRoot) 'AISC2026-SignMate_Frontend'
    foreach ($name in @('.env', '.env.local')) {
        $file = Join-Path $frontend $name
        if (Test-Path -LiteralPath $file) {
            foreach ($line in Get-Content -LiteralPath $file) {
                if ($line -match '^\s*VITE_FIREBASE_PROJECT_ID\s*=\s*(.+?)\s*$') {
                    $FirebaseProjectId = $Matches[1].Trim().Trim('"').Trim("'")
                }
            }
        }
    }
}
if (-not $FirebaseProjectId) {
    throw 'Set FIREBASE_PROJECT_ID or pass -FirebaseProjectId (same project as frontend).'
}
$env:FIREBASE_PROJECT_ID = $FirebaseProjectId
$env:SPRING_PROFILES_ACTIVE = 'local'
if (-not $env:JAVA_HOME) {
    $javaPath = (Get-Command java -ErrorAction Stop).Source
    $env:JAVA_HOME = Split-Path (Split-Path $javaPath)
}
Push-Location $PSScriptRoot
try {
    & (Join-Path $PSScriptRoot 'invoke-maven.ps1') spring-boot:run
    if ($LASTEXITCODE -ne 0) { throw "Backend stopped with exit code $LASTEXITCODE" }
} finally { Pop-Location }
