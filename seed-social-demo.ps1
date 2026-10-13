param(
    [string]$Email = 'hongthanh3aqn@gmail.com',
    [string]$UserId = '',
    [string]$DatabaseHost = 'localhost',
    [ValidateRange(1,65535)][int]$DatabasePort = 5432,
    [string]$DatabaseName = 'signmate',
    [string]$DatabaseUser = 'signmate'
)
$ErrorActionPreference = 'Stop'
if ($UserId) { $UserId = ([guid]$UserId).ToString() }
$psqlCommand = Get-Command psql.exe -ErrorAction SilentlyContinue
$psqlPath = if ($psqlCommand) { $psqlCommand.Source } else { 'C:\Program Files\PostgreSQL\18\bin\psql.exe' }
if (-not (Test-Path -LiteralPath $psqlPath)) { throw 'Install PostgreSQL client tools and add psql.exe to PATH.' }
$previousEncoding = $env:PGCLIENTENCODING
$previousPassword = $env:PGPASSWORD
$securePassword = $null
try {
    $env:PGCLIENTENCODING = 'UTF8'
    # Match run-postgres.ps1: reuse DATABASE_PASSWORD, otherwise prompt in PowerShell.
    if ($env:DATABASE_PASSWORD) {
        $env:PGPASSWORD = $env:DATABASE_PASSWORD
        Write-Host 'Using DATABASE_PASSWORD, as run-postgres.ps1 does.'
    } else {
        $securePassword = Read-Host "Password for PostgreSQL role $DatabaseUser (same as run-postgres.ps1)" -AsSecureString
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        try { $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
    }
    if (-not $env:PGPASSWORD) { throw 'A PostgreSQL application password is required.' }
    Write-Host "Adding social demo data for $Email in ${DatabaseHost}:$DatabasePort/$DatabaseName as $DatabaseUser."
    & $psqlPath -X -w -h $DatabaseHost -p $DatabasePort -U $DatabaseUser -d $DatabaseName `
        -v ON_ERROR_STOP=1 -v "target_email=$Email" -v "target_user_id=$UserId" -f (Join-Path $PSScriptRoot 'scripts/seed-social-demo.sql')
    if ($LASTEXITCODE -ne 0) { throw 'Seed failed. Connection/authentication failures make no database changes; SQL failures roll back the transaction. Check the preceding error.' }
    Write-Host 'Done. Refresh Friends, Friend Requests and Recent Calls in the application.'
} finally {
    if ($securePassword) { $securePassword.Dispose() }
    $env:PGPASSWORD = $previousPassword
    $env:PGCLIENTENCODING = $previousEncoding
}
