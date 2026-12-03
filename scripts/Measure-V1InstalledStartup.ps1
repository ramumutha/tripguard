# App-only startup evidence; never installs or executes instrumentation.
param([ValidatePattern('^[A-Za-z0-9._:-]+$')][string]$Device='emulator-5554')
$ErrorActionPreference='Stop'
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('Installed-Startup-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
function Run([string]$name,[string]$arguments,[int]$timeout=20){
    $out=Join-Path $dir "$name.log"
    $err=Join-Path $dir "$name.stderr.log"
    $p=Start-Process -FilePath $adb -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null=$p.Handle
    if(!$p.WaitForExit($timeout*1000)){
        $p.Kill();$p.WaitForExit()
        throw "$name TIMEOUT"
    }
    $p.Refresh()
    if($p.ExitCode -ne 0){throw "$name EXIT_$($p.ExitCode); inspect $err"}
    return (Get-Content $out -Raw)
}
try{
    Write-Host "EVIDENCE=$dir"
    $devices=Run 'devices' 'devices -l'
    if($devices -notmatch ([regex]::Escape($Device)+'\s+device\b')){throw 'DEVICE_NOT_CONNECTED'}
    $boot=Run 'boot' "-s $Device shell getprop sys.boot_completed"
    if($boot.Trim() -ne '1'){throw 'ANDROID_NOT_READY'}
    $apk=Run 'package' "-s $Device shell pm path com.spenmer.tripguard"
    $base=@($apk -split '\r?\n' | Where-Object {$_ -match '^package:/.*\/base\.apk$'})
    if($base.Count -ne 1){throw 'BASE_APK_PATH_NOT_VERIFIED'}
    $remote=$base[0].Substring(8)
    $hash=Run 'installed-sha' "-s $Device shell sha256sum $remote" 60
    Write-Host $hash
    if($hash -notmatch '^8646281FEDBC7970639DFFCCC8A936B43F8CBDE7112CAC57CE7889B3AFAFD348\s'){throw 'INSTALLED_APK_HASH_MISMATCH'}
    Write-Host 'INSTALLED_BUILD_SOURCE=38fec96; HASH=PASS'
    $launch=Run 'cold-launch' "-s $Device shell am start -S -W -n com.spenmer.tripguard/.MainActivity" 90
    Write-Host $launch
    if($launch -notmatch 'Status:\s*ok' -or $launch -notmatch 'TotalTime:\s*\d+' -or $launch -match 'Timeout|Error:|LaunchState:\s*UNKNOWN'){throw 'COLD_START_NOT_VERIFIED'}
    Start-Sleep -Seconds 5
    $pidBefore=(Run 'pid-before' "-s $Device shell pidof com.spenmer.tripguard").Trim()
    $fg=Run 'foreground' "-s $Device shell dumpsys activity activities" 30
    if($fg -notmatch '(?m)(mResumedActivity|topResumedActivity).*com\.spenmer\.tripguard/'){throw 'APP_NOT_FOREGROUND'}
    Write-Host "STARTUP_RUNTIME=PASS; PID=$pidBefore"
    Start-Sleep -Seconds 15
    $pidAfter=(Run 'pid-after' "-s $Device shell pidof com.spenmer.tripguard").Trim()
    if($pidAfter -ne $pidBefore){throw 'APP_PROCESS_CHANGED'}
    Write-Host 'PROCESS_SURVIVAL=PASS'
    $mem=Run 'memory' "-s $Device shell dumpsys meminfo com.spenmer.tripguard" 30
    $mem -split '\r?\n' | Where-Object {$_ -match 'TOTAL PSS|TOTAL RSS|^\s*TOTAL\s'} | Write-Host
    try{
        $runner=Run 'runner-state' "-s $Device shell pm list instrumentation"
        Write-Host $runner
        Write-Host 'RUNNER_STATE_ONLY=NOT_VERSION_QUALIFIED'
    }catch{Write-Warning 'Runner state unavailable'}
}finally{
    try{
        $exitInfo=Run 'exit-info' "-s $Device shell dumpsys activity exit-info com.spenmer.tripguard" 15
        $exitInfo -split '\r?\n' | Select-String 'timestamp=|reason=|description=' | Select-Object -First 12 | ForEach-Object {$_.Line} | Write-Host
    }catch{Write-Warning 'Exit info unavailable'}
    try{$null=Run 'crash' "-s $Device logcat -d -b crash -t 500" 15}catch{Write-Warning 'Crash buffer unavailable'}
    Write-Host "EVIDENCE=$dir"
    Write-Host 'CUMULATIVE_QUALIFICATION=398; INSTALL=NO; REBUILD=NO; REBOOT=NO; DATA_WIPE=NO; TEST_EXECUTION=NO'
}
