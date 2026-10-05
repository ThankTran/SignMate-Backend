$MavenArguments = @($args)
$ErrorActionPreference = 'Stop'
# Reuse the verified Maven distribution already downloaded by the wrapper.
# This avoids the Windows wrapper bootstrap failing before Maven starts.
$properties = Get-Content -LiteralPath (Join-Path $PSScriptRoot '.mvn/wrapper/maven-wrapper.properties') -Raw
if ($properties -notmatch 'apache-maven/([0-9.]+)/') { throw 'Cannot determine the configured Maven version.' }
$version = $Matches[1]
$cache = Join-Path $env:USERPROFILE ".m2/wrapper/dists/apache-maven-$version"
$cached = if (Test-Path -LiteralPath $cache) { Get-ChildItem -LiteralPath $cache -Filter mvn.cmd -File -Recurse | Select-Object -First 1 }
$installed = Get-Command mvn.cmd -ErrorAction SilentlyContinue
$command = if ($cached) { $cached.FullName } elseif ($installed) { $installed.Source } else { Join-Path $PSScriptRoot 'mvnw.cmd' }
Push-Location $PSScriptRoot
try {
    # Keep CLI output separate from IDE-generated classes in target/classes.
    & $command "-Dsignmate.build.directory=$(Join-Path $PSScriptRoot 'target/maven-cli')" @MavenArguments
    if ($LASTEXITCODE -ne 0) { throw "Maven failed (exit $LASTEXITCODE). See the preceding error." }
} finally { Pop-Location }
