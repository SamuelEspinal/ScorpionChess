param([string]$Bridge = 'D:\Coding Folder\lichess-bot', [switch]$Upgrade)
$ErrorActionPreference = 'Stop'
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
$actualHash = (Get-FileHash -LiteralPath $manifest.jar -Algorithm SHA256).Hash.ToLowerInvariant()
if ($actualHash -ne $manifest.sha256) { throw 'Engine changed. Re-run prepare_bridge.py to record the new build.' }
$configHash = (Get-FileHash -LiteralPath $configPath -Algorithm SHA256).Hash.ToLowerInvariant()
if ($configHash -ne $manifest.config_sha256) { throw 'Configuration changed. Regenerate its launch manifest with prepare_bridge.py.' }
if ($Upgrade) { Write-Host 'The -Upgrade flag permanently converts the token account to BOT.' }
$logPath = Join-Path $Bridge ('scorpion-data/session-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.log')
$launchArguments = @('lichess-bot.py', '--config', $configPath, '--logfile', $logPath)
if ($Upgrade) { $launchArguments += '-u' }
Push-Location $Bridge
try { & '.\venv\Scripts\python.exe' @launchArguments }
finally { Pop-Location }
