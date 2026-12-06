param([string]$Label = 'current')
$ErrorActionPreference = 'Stop'
if ($Label -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a simple report label.' }
$repoPath = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
Push-Location $repoPath
try {
    & .\mvnw.cmd -o '-DskipTests' test-compile
    if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
    & (Join-Path $env:JAVA_HOME 'bin/java.exe') -Xmx512m -cp 'target/test-classes;target/classes;target/ScorpionChess-1.0-SNAPSHOT.jar' engine.Player.ai.SearchBenchmark $Label
    if ($LASTEXITCODE -ne 0) { throw 'Profile comparison failed.' }
} finally { Pop-Location }
