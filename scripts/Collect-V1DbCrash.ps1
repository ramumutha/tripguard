# Read-only post-crash evidence. No restart, test, install or build.
$ErrorActionPreference='Stop'
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$device='emulator-5554'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('DB-Crash-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
if(!(Test-Path $adb)){throw 'ADB_NOT_FOUND'}
function Collect([string]$name,[string]$arguments){
    $out=Join-Path $dir "$name.log"
    $err=Join-Path $dir "$name.stderr.log"
    $p=Start-Process -FilePath $adb -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    if(!$p.WaitForExit(30000)){
        $p.Kill()
        $p.WaitForExit()
        Write-Host "$name=TIMEOUT"
        return
    }
    Write-Host "$name=EXIT_$($p.ExitCode)"
}
Write-Host "EVIDENCE=$dir"
Collect 'devices' 'devices -l'
if((Get-Content (Join-Path $dir 'devices.log') -Raw) -notmatch 'emulator-5554\s+device\b'){throw 'DEVICE_NOT_CONNECTED'}
Collect 'crash' "-s $device logcat -d -b crash -t 2000"
Collect 'events' "-s $device logcat -d -b events -t 4000"
Collect 'main' "-s $device logcat -d -b main -t 4000"
Collect 'system' "-s $device logcat -d -b system -t 4000"
Collect 'app-exit' "-s $device shell dumpsys activity exit-info com.spenmer.tripguard"
Collect 'test-exit' "-s $device shell dumpsys activity exit-info com.spenmer.tripguard.test"
Collect 'memory' "-s $device shell dumpsys meminfo"
Collect 'storage' "-s $device shell df -h /data"
Collect 'abi' "-s $device shell getprop ro.product.cpu.abilist"
Collect 'page-size' "-s $device shell getconf PAGE_SIZE"
Write-Host '=== CRASH BUFFER (review before sharing) ==='
Get-Content (Join-Path $dir 'crash.log') -Tail 100
Write-Host '=== EXIT REASONS ==='
Get-ChildItem $dir -Filter '*-exit.log' | Select-String -Pattern 'timestamp=|reason=|subreason=|description=|process=' | Select-Object -First 30 | ForEach-Object {$_.Line}
Write-Host '=== TARGETED ERROR LINES ==='
Get-ChildItem $dir -Filter '*.log' | Where-Object {$_.Name -in @('main.log','system.log','events.log')} | Select-String -Pattern 'FATAL EXCEPTION|Fatal signal|UnsatisfiedLinkError|Caused by:|am_crash.*tripguard|am_proc_died.*tripguard|am_kill.*tripguard|failed to attach' | Select-Object -Last 50 | ForEach-Object {$_.Line}
Write-Host 'TEST_EXECUTION=NO; REBUILD=NO; REINSTALL=NO; DATA_WIPE=NO'
Write-Host "EVIDENCE=$dir"
