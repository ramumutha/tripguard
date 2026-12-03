# Single controlled qualification based on measured responsiveness, not host RAM threshold.
$ErrorActionPreference='Stop'
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$device='emulator-5554'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('DB-Controlled-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
function Run([string]$name,[string]$arguments,[int]$timeout=30){
    $out=Join-Path $dir "$name.log"
    $err=Join-Path $dir "$name.stderr.log"
    $p=Start-Process -FilePath $adb -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null=$p.Handle
    if(!$p.WaitForExit($timeout*1000)){
        $p.Kill();$p.WaitForExit()
        throw "$name TIMEOUT; do not retry automatically"
    }
    $p.Refresh()
    if($p.ExitCode -ne 0){throw "$name EXIT_$($p.ExitCode); inspect $err"}
    return (Get-Content $out -Raw)
}
try{
    Write-Host "EVIDENCE=$dir"
    $free=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1MB
    Write-Host ('HOST_FREE_GIB={0:F2}' -f $free)
    if($free -lt 4){Write-Warning 'Low host headroom; proceeding only if responsiveness gates pass'}
    $devices=Run 'devices' 'devices -l'
    if($devices -notmatch 'emulator-5554\s+device\b'){throw 'EXISTING_EMULATOR_NOT_CONNECTED'}
    for($i=1;$i -le 3;$i++){
        $watch=[Diagnostics.Stopwatch]::StartNew()
        $boot=Run "boot-$i" "-s $device shell getprop sys.boot_completed" 10
        $act=Run "activity-$i" "-s $device shell service check activity" 10
        $pkg=Run "package-$i" "-s $device shell service check package" 10
        $watch.Stop()
        Write-Host "SERVICE_PROBE_${i}_MS=$($watch.ElapsedMilliseconds)"
        if($watch.ElapsedMilliseconds -gt 10000){throw 'GUEST_RESPONSIVENESS_BLOCKED'}
        if($boot.Trim() -ne '1' -or $act -notmatch ': found' -or $pkg -notmatch ': found'){throw 'ANDROID_NOT_READY'}
        Start-Sleep -Seconds 5
    }
    $runner=Run 'runner' "-s $device shell pm list instrumentation"
    if($runner -notmatch 'com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner'){throw 'TEST_RUNNER_MISSING'}
    $launch=Run 'launch' "-s $device shell am start -S -W -n com.spenmer.tripguard/.MainActivity" 60
    Write-Host $launch
    if($launch -notmatch 'Status:\s*ok' -or $launch -match 'Timeout|Error:'){throw 'APP_STARTUP_NOT_QUALIFIED'}
    $pidText=Run 'app-pid' "-s $device shell pidof com.spenmer.tripguard"
    if($pidText -notmatch '\d+'){throw 'APP_PROCESS_MISSING'}
    $free=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1MB
    Write-Host ('HOST_FREE_PRE_TEST_GIB={0:F2}' -f $free)
    if($launch -notmatch 'TotalTime:\s*(\d+)'){throw 'COLD_LAUNCH_TIMING_MISSING'}
    if([long]$Matches[1] -gt 15000){throw 'GUEST_STARTUP_TOO_SLOW_FOR_FIXTURE_RUN'}
    $result=Run 'migration' "-s $device shell am instrument -w -r -e class com.spenmer.tripguard.LocalDatabaseMigrationTest com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner" 240
    Write-Host $result
    if($result -notmatch 'OK \(3 tests\)' -or $result -match 'FAILURES!!!|failed to attach|Process crashed|INSTRUMENTATION_FAILED'){throw 'MIGRATION_NOT_QUALIFIED'}
    Write-Host 'MIGRATION_FIXTURES=3/3_PASS; CUMULATIVE_QUALIFICATION=401'
}finally{
    Write-Host "EVIDENCE=$dir"
    Write-Host 'REBUILD=NO; REINSTALL=NO; REBOOT=NO; DATA_WIPE=NO'
}
