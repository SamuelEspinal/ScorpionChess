param([string]$Label = 'current', [string]$Version = '1.0.1')
$ErrorActionPreference = 'Stop'
if ($Label -notmatch '^[a-zA-Z0-9-]+$') { throw 'Use a simple report label.' }
$repoPath = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
Push-Location $repoPath
try {
    if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw 'Use a numeric release version.' }
    & .\mvnw.cmd -o "-Drevision=$Version" '-DskipTests' test-compile
    if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
    $buildPath = "target/build-$Version"
    & (Join-Path $env:JAVA_HOME 'bin/java.exe') -Xmx512m -cp "$buildPath/test-classes;$buildPath/classes;$buildPath/ScorpionChess-$Version.jar" engine.ai.search.SearchBenchmark $Label
    if ($LASTEXITCODE -ne 0) { throw 'Profile comparison failed.' }
} finally { Pop-Location }
