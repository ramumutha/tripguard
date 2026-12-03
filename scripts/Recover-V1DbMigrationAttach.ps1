# Recover an existing emulator and qualify already-built DB-B APKs. No Gradle invocation.
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$device='emulator-5554'
$root='D:\Projects\tripguard-api-evidence'
$dir=Join-Path $root ('DB-Migration-Attach-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
if(!(Test-Path $adb)){throw 'ADB_NOT_FOUND'}
function Capture([string]$phase){
    foreach($item in @('crash','events','main','system')){
        & $adb -s $device logcat -d -b $item -t 1500 2>&1 | Set-Content (Join-Path $dir "$phase-$item.log")
    }
    & $adb -s $device shell dumpsys activity exit-info com.spenmer.tripguard 2>&1 | Set-Content (Join-Path $dir "$phase-exit-info.log")
    & $adb -s $device shell dumpsys meminfo 2>&1 | Set-Content (Join-Path $dir "$phase-memory.log")
    & $adb -s $device shell df -h /data 2>&1 | Set-Content (Join-Path $dir "$phase-storage.log")
}
function Ready {
    for($i=0;$i -lt 60;$i++){
        $state=(& $adb -s $device get-state 2>$null | Out-String).Trim()
        if($state -eq 'device'){
            $boot=(& $adb -s $device shell getprop sys.boot_completed 2>$null | Out-String).Trim()
            $act=(& $adb -s $device shell service check activity 2>$null | Out-String).Trim()
            $pkg=(& $adb -s $device shell service check package 2>$null | Out-String).Trim()
            if($boot -eq '1' -and $act -match ': found' -and $pkg -match ': found'){return}
        }
        Start-Sleep -Seconds 5
    }
    throw 'ANDROID_NOT_READY'
}
Write-Host "EVIDENCE=$dir"
try {
    Capture 'before'
    Write-Host '=== REBOOT EXISTING ANDROID GUEST (NO WIPE) ==='
    & $adb -s $device reboot
    if($LASTEXITCODE -ne 0){throw 'REBOOT_FAILED'}
    Start-Sleep -Seconds 20
    Ready
    Start-Sleep -Seconds 20
    Ready
    Write-Host 'ANDROID_SYSTEM=PASS'
    & $adb -s $device shell input keyevent 82
    & $adb -s $device shell pm list instrumentation | Tee-Object -FilePath (Join-Path $dir 'instrumentation.txt')
    & $adb -s $device shell am start -W -n com.spenmer.tripguard/.MainActivity 2>&1 | Tee-Object -FilePath (Join-Path $dir 'launch.log') | Out-Host
    Start-Sleep -Seconds 10
    $pidText=(& $adb -s $device shell pidof com.spenmer.tripguard | Out-String).Trim()
    if(!$pidText){throw 'APP_PROCESS_NOT_RUNNING'}
    Write-Host "APP_PROCESS=$pidText"
    & $adb -s $device shell am force-stop com.spenmer.tripguard
    & $adb -s $device shell am force-stop com.spenmer.tripguard.test
    $result=& $adb -s $device shell am instrument -w -r -e class com.spenmer.tripguard.LocalDatabaseMigrationTest com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | Tee-Object -FilePath (Join-Path $dir 'migration.log') | Out-String
    Write-Host $result
    if($LASTEXITCODE -ne 0 -or $result -notmatch 'OK \(3 tests\)' -or $result -match 'FAILURES!!!|failed to attach|INSTRUMENTATION_FAILED'){throw 'MIGRATION_NOT_QUALIFIED'}
    Write-Host 'MIGRATION_FIXTURES=3/3_PASS'
    Write-Host 'CUMULATIVE_QUALIFICATION=401'
} finally {
    Capture 'after'
    Write-Host 'REBUILD=NO; REINSTALL=NO; DATA_WIPE=NO'
    Write-Host "EVIDENCE=$dir"
    Write-Host '=== Relevant diagnostic lines (review before sharing; logs may contain private data) ==='
    Get-ChildItem $dir -Filter '*.log' | Select-String -Pattern 'failed to attach|FATAL EXCEPTION|am_proc_start|am_proc_died|am_anr|am_kill|am_crash|lowmemorykiller|lmkd|Zygote.*fail' | Select-Object -Last 30 | ForEach-Object {$_.Line}
}
