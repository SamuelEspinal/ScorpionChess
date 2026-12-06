param([string]$Bridge = 'D:\Coding Folder\lichess-bot', [string]$Username = 'ScorpionChessBOT', [switch]$Upgrade, [switch]$CheckOnly)
$ErrorActionPreference = 'Stop'
$env:PYTHONIOENCODING = 'utf-8'
function Get-Sha256([string]$Path) {
    $algorithm = [System.Security.Cryptography.SHA256]::Create()
    $stream = [System.IO.File]::OpenRead($Path)
    try { return [BitConverter]::ToString($algorithm.ComputeHash($stream)).Replace('-', '').ToLowerInvariant() }
    finally { $stream.Dispose(); $algorithm.Dispose() }
}
if (-not $env:LICHESS_BOT_TOKEN) {
    $env:LICHESS_BOT_TOKEN = [Environment]::GetEnvironmentVariable('LICHESS_BOT_TOKEN', 'User')
}
if (-not $env:LICHESS_BOT_TOKEN) { throw 'Set your user LICHESS_BOT_TOKEN first.' }
$configPath = Join-Path $Bridge 'scorpion.yml'
$manifestPath = Join-Path $Bridge 'scorpion-data/launch-manifest.json'
if (-not (Test-Path -LiteralPath $configPath) -or -not (Test-Path -LiteralPath $manifestPath)) {
    throw 'Run prepare_bridge.py first.'
}
$manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
$actualHash = Get-Sha256 $manifest.jar
if ($actualHash -ne $manifest.sha256) { throw 'Engine changed. Re-run prepare_bridge.py to record the new build.' }
$configHash = Get-Sha256 $configPath
if ($configHash -ne $manifest.config_sha256) { throw 'Configuration changed. Regenerate its launch manifest with prepare_bridge.py.' }
if ($Upgrade) { Write-Host 'The -Upgrade flag permanently converts the token account to BOT.' }
$logPath = Join-Path $Bridge ('scorpion-data/session-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.log')
$launchArguments = @('lichess-bot.py', '--config', $configPath, '--logfile', $logPath)
if ($Upgrade) { $launchArguments += '-u' }
$trackerPath = Join-Path $PSScriptRoot 'ratings.py'
$pythonPath = Join-Path $Bridge 'venv/Scripts/python.exe'
$ratingPath = Join-Path $Bridge 'scorpion-data'
$accountArguments = @('--username', $Username)
if ($Upgrade -or $CheckOnly) { $accountArguments += '--allow-upgrade' }
& $pythonPath (Join-Path $PSScriptRoot 'verify_account.py') @accountArguments
if ($LASTEXITCODE -ne 0) { throw 'Account preflight failed; bridge was not launched.' }
if ($CheckOnly) { Write-Host 'Launch preflight passed. No account conversion or games started.'; return }
Push-Location $Bridge
try {
    & $pythonPath $trackerPath --username $Username --manifest $manifestPath --output $ratingPath --run $pythonPath @launchArguments
    $bridgeExitCode = $LASTEXITCODE
}
finally { Pop-Location }
exit $bridgeExitCode
