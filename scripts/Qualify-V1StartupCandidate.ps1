# Reuse the 38fec96 build; no Gradle or data reset.
param([ValidatePattern('^[A-Za-z0-9._:-]+$')][string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('Startup-Runtime-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
function Run([string]$name,[string]$arguments,[int]$timeout=30){
    $out=Join-Path $dir "$name.log"
    $err=Join-Path $dir "$name.stderr.log"
    $p=Start-Process -FilePath $adb -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null=$p.Handle
    if(!$p.WaitForExit($timeout*1000)){
        $p.Kill();$p.WaitForExit()
        throw "$name TIMEOUT; no automatic retry"
    }
    $p.Refresh()
    if($p.ExitCode -ne 0){throw "$name EXIT_$($p.ExitCode); inspect $err"}
    return (Get-Content $out -Raw)
}
$qualified=398
try{
    Write-Host "EVIDENCE=$dir"
    $source=(git rev-parse HEAD).Trim()
    Write-Host "SOURCE=$source; BUILD_SOURCE=38fec96a49dc56a685b663c97d16c477be364b33"
    git diff --quiet 38fec96a49dc56a685b663c97d16c477be364b33 HEAD -- android
    if($LASTEXITCODE -ne 0){throw 'ANDROID_SOURCE_CHANGED_REBUILD_REQUIRED'}
    git diff --quiet HEAD -- android
    if($LASTEXITCODE -ne 0){throw 'ANDROID_TRACKED_LOCAL_CHANGES'}
    $main=Join-Path (Get-Location) 'android\app\build\outputs\apk\debug\app-debug.apk'
    $test=Join-Path (Get-Location) 'android\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
    foreach($apk in @($main,$test)){
        if(!(Test-Path $apk)){throw "APK_MISSING: $apk"}
        $item=Get-Item $apk
        $hash=(Get-FileHash $apk -Algorithm SHA256).Hash
        Write-Host "APK=$($item.Name); BYTES=$($item.Length); SHA256=$hash"
    }
    Write-Host ('HOST_FREE_GIB={0:F2}' -f ((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory/1MB))
    $devices=Run 'devices' 'devices -l'
    if($devices -notmatch ([regex]::Escape($Device)+'\s+device\b')){throw 'DEVICE_NOT_CONNECTED'}
    $boot=Run 'boot' "-s $Device shell getprop sys.boot_completed" 15
    $act=Run 'activity' "-s $Device shell service check activity" 15
    $pkg=Run 'package' "-s $Device shell service check package" 15
    if($boot.Trim() -ne '1' -or $act -notmatch ': found' -or $pkg -notmatch ': found'){throw 'ANDROID_NOT_READY'}
    Write-Host 'ANDROID_SYSTEM=PASS'
    foreach($entry in @(@{name='main-install';path=$main},@{name='test-install';path=$test})){
        $result=Run $entry.name ('-s '+$Device+' install --no-streaming -r "'+$entry.path+'"') 180
        Write-Host $result
        if($result -notmatch '(?m)^Success\s*$'){throw 'INSTALL_NOT_VERIFIED'}
    }
    $runner=Run 'runner' "-s $Device shell pm list instrumentation"
    if($runner -notmatch 'com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner'){throw 'TEST_RUNNER_MISSING'}
    $launch=Run 'launch' "-s $Device shell am start -S -W -n com.spenmer.tripguard/.MainActivity" 90
    Write-Host $launch
    if($launch -notmatch 'Status:\s*ok' -or $launch -notmatch 'TotalTime:\s*\d+' -or $launch -match 'Timeout|Error:|LaunchState:\s*UNKNOWN'){throw 'STARTUP_NOT_VERIFIED'}
    Start-Sleep -Seconds 5
    $pidText=Run 'pid' "-s $Device shell pidof com.spenmer.tripguard"
    if($pidText -notmatch '\d+'){throw 'APP_PROCESS_MISSING'}
    $foreground=Run 'foreground' "-s $Device shell dumpsys activity activities"
    if($foreground -notmatch '(?m)(mResumedActivity|topResumedActivity).*com\.spenmer\.tripguard/'){throw 'APP_NOT_FOREGROUND'}
    Write-Host "STARTUP_RUNTIME=PASS; PID=$($pidText.Trim())"
    try{
        $mem=Run 'memory' "-s $Device shell dumpsys meminfo com.spenmer.tripguard" 30
        $mem -split '\r?\n' | Where-Object {$_ -match 'TOTAL PSS|TOTAL RSS|^\s*TOTAL\s'} | Write-Host
    }catch{Write-Warning "Memory sample unavailable: $_"}
    $cases=@(
        @{name='startup-fixture';class='com.spenmer.tripguard.NavigationTest#workspaceDeferredUntilLocalAccess';count=1},
        @{name='migration-fixtures';class='com.spenmer.tripguard.LocalDatabaseMigrationTest';count=3}
    )
    foreach($case in $cases){
        $result=Run $case.name ("-s $Device shell am instrument -w -r -e class "+$case.class+" com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner") 300
        Write-Host $result
        if($result -notmatch ('OK \('+$case.count+' tests?\)') -or $result -match 'FAILURES!!!|Process crashed|failed to attach|INSTRUMENTATION_FAILED'){throw "$($case.name) NOT_QUALIFIED"}
        $qualified+=$case.count
        Write-Host "$($case.name)=PASS; COUNT=$($case.count)"
    }
}finally{
    Write-Host "CUMULATIVE_QUALIFICATION=$qualified"
    try{ $null=Run 'exit-info' "-s $Device shell dumpsys activity exit-info com.spenmer.tripguard" 15 }catch{Write-Warning 'Exit info unavailable'}
    try{ $null=Run 'crash' "-s $Device logcat -d -b crash -t 500" 15 }catch{Write-Warning 'Crash buffer unavailable'}
    Write-Host "EVIDENCE=$dir"
    Write-Host 'REBUILD=NO; REBOOT=NO; DATA_WIPE=NO'
}
