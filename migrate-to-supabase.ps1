param([string]$LocalUser = 'signmate', [switch]$Apply)
$ErrorActionPreference = 'Stop'
$bin = Join-Path $env:ProgramFiles 'PostgreSQL/18/bin'
foreach ($tool in @('psql','pg_dump','pg_restore')) {
    if (-not (Test-Path (Join-Path $bin "$tool.exe"))) { throw "Missing PostgreSQL 18 tool: $tool" }
}
$backupDir = Join-Path $PSScriptRoot ('data/migration-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0,8))
New-Item -ItemType Directory -Path $backupDir | Out-Null
$archive = Join-Path $backupDir 'signmate.dump'
$sql = Join-Path $backupDir 'restore.sql'
$list = Join-Path $backupDir 'restore.list'
$guard = Join-Path $backupDir 'guard.sql'
$verify = Join-Path $backupDir 'verify.sql'
$utf8 = New-Object System.Text.UTF8Encoding($false)
$names = @('PGPASSWORD','PGSSLMODE','PGOPTIONS','PGCLIENTENCODING')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
function Set-HiddenPassword([string]$Prompt) {
    $secret = Read-Host $Prompt -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    try { $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer); $secret.Dispose() }
    if (-not $env:PGPASSWORD) { throw 'Password is required.' }
}
try {
    $env:PGOPTIONS = $null
    $env:PGCLIENTENCODING = 'UTF8'
    $env:PGSSLMODE = 'prefer'
    Set-HiddenPassword 'LOCAL PostgreSQL password'
    Write-Host 'Backing up public schema and data. Keep all source backends stopped until migration finishes.'
    & "$bin/pg_dump.exe" -w -h localhost -p 5432 -U $LocalUser -d signmate --format=custom --schema=public --no-owner --no-acl --file=$archive
    if ($LASTEXITCODE -ne 0) { throw 'Backup failed. Supabase was not changed.' }
    $entries = & "$bin/pg_restore.exe" --list $archive
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read backup.' }
    # Supabase already owns the public schema; retain its ownership and metadata.
    $entries = $entries | Where-Object { $_ -notmatch '\sSCHEMA - public\s' -and $_ -notmatch '\sCOMMENT - SCHEMA public\s' }
    [IO.File]::WriteAllLines($list, [string[]]$entries, $utf8)
    & "$bin/pg_restore.exe" --no-owner --no-acl --use-list=$list --file=$sql $archive
    if ($LASTEXITCODE -ne 0) { throw 'Cannot prepare restore SQL.' }
    $countSql = @'
SELECT format('DO $check$ BEGIN IF (SELECT count(*) FROM public.%I) <> %s THEN RAISE EXCEPTION ''Row count mismatch: %I''; END IF; END $check$;',
 tablename, (xpath('/row/n/text()', query_to_xml(format('SELECT count(*) AS n FROM public.%I', tablename), false, true, '')))[1]::text, tablename)
FROM pg_tables WHERE schemaname='public' ORDER BY tablename;
'@
    $checks = & "$bin/psql.exe" -X -w -h localhost -p 5432 -U $LocalUser -d signmate -At -v ON_ERROR_STOP=1 -c $countSql
    if ($LASTEXITCODE -ne 0) { throw 'Cannot read source table counts.' }
    $security = @'
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon, authenticated;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM anon, authenticated;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM PUBLIC, anon, authenticated;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM anon, authenticated;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon, authenticated;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON FUNCTIONS FROM PUBLIC, anon, authenticated;
SELECT count(*) AS imported_accounts FROM public.app_users;
'@
    [IO.File]::WriteAllText($verify, ($checks -join "`n") + "`n" + $security, $utf8)
    [IO.File]::WriteAllText($guard, @'
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
             WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','S','f')) THEN
    RAISE EXCEPTION 'Target public schema is not empty. Refusing to overwrite.';
  END IF;
END $$;
'@, $utf8)
    $env:PGSSLMODE = 'require'
    # Use the same native hidden prompt as check-supabase-migration.ps1.
    # Never reuse the local password for the remote database.
    $env:PGPASSWORD = $null
    $connection = @('-X','-W','-h','aws-0-ap-south-1.pooler.supabase.com','-p','5432','-U','postgres.jyfezfqeskisjsvbovnu','-d','postgres','-v','ON_ERROR_STOP=1','-P','pager=off')
    Write-Host 'Testing full restore on PostgreSQL 17 inside a transaction, then rolling back.'
    Write-Host 'Enter your SUPABASE database password at the native Password prompt (input is invisible).'
    & "$bin/psql.exe" @connection -c BEGIN -f $guard -f $sql -f $verify -c ROLLBACK
    if ($LASTEXITCODE -ne 0) { throw "Rehearsal failed. Connection/authentication failures make no changes; SQL failures roll back the transaction. See the preceding psql error. Backup: $backupDir" }
    if ($Apply) {
        Write-Host 'Rehearsal passed. Importing and checking row counts before commit.'
        Write-Host 'Enter the same SUPABASE database password again for the final import.'
        & "$bin/psql.exe" @connection -c BEGIN -f $guard -f $sql -f $verify -c COMMIT
        if ($LASTEXITCODE -ne 0) { throw 'Import failed. Inspect the error and database state before retrying.' }
        Write-Host 'Migration committed. Start run-supabase.ps1 and verify login using the existing account.'
    } else {
        Write-Host 'Rehearsal passed; target changes rolled back. Run again with -Apply to migrate.'
    }
    Write-Host "Local backup retained at $backupDir (ignored by Git)."
} finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
