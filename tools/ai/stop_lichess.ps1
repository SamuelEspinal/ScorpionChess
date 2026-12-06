param([string]$Bridge = 'D:\Coding Folder\lichess-bot', [switch]$CheckOnly)
$ErrorActionPreference = 'Stop'
$configPath = Join-Path $Bridge 'scorpion.yml'
$candidates = @(Get-CimInstance Win32_Process | Where-Object {
    $_.Name -eq 'python.exe' -and $_.CommandLine -like '*lichess-bot.py*' -and
    $_.CommandLine -notlike '*ratings.py*' -and $_.CommandLine.Contains($configPath)
})
# Windows venv launchers can wrap the real Python process; choose its leaf, not the wrapper.
$leaves = @($candidates | Where-Object {
    $candidateId = $_.ProcessId
    -not ($candidates | Where-Object ParentProcessId -eq $candidateId)
})
if ($leaves.Count -eq 0) { Write-Host 'No matching bridge is running.'; return }
if ($leaves.Count -ne 1) { throw 'Multiple matching bridges found; refusing an ambiguous stop.' }
$bridgeProcess = $leaves[0]
if ($CheckOnly) { Write-Host "Verified active bridge PID $($bridgeProcess.ProcessId); no stop sent."; return }
$started = ([DateTime]$bridgeProcess.CreationDate).ToUniversalTime().Ticks
$markerPath = Join-Path $Bridge "scorpion-data/stop-$($bridgeProcess.ProcessId)-$started.json"
& (Join-Path $Bridge 'venv/Scripts/python.exe') (Join-Path $PSScriptRoot 'stop_bridge.py') --pid $bridgeProcess.ProcessId --marker $markerPath
if ($LASTEXITCODE -ne 0) { throw 'Graceful stop request failed.' }
Write-Host 'Graceful shutdown requested; current games will finish first.'
