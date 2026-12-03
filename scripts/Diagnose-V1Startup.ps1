param([ValidateRange(1,10)][int]$Samples=5)
$ErrorActionPreference='Stop'
$Repo=Split-Path -Parent $PSScriptRoot
Set-Location $Repo
if((git branch --show-current).Trim() -ne 'feat/core-completion'){throw 'Unexpected branch'}
$Source=(git rev-parse HEAD).Trim()
$Expected='c1129079640b9e3c2b7536c0c33d5e2ea1d3a9cd'
if($Source -ne $Expected -and (git diff --name-only $Expected HEAD -- android)){throw 'APK source differs; build separately before profiling'}
. "$PSScriptRoot\Enter-TripGuardEnvironment.ps1"
$device=$env:ANDROID_SERIAL
$pkg='com.spenmer.tripguard.acceptance'
$component="$pkg/com.spenmer.tripguard.MainActivity"
$stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' "V1StartupDiagnostics-$stamp"
New-Item -ItemType Directory -Force $dir | Out-Null
function Capture($Name,[string[]]$ArgsList){
    $output=(& $TGAdb -s $device @ArgsList 2>&1 | Out-String)
    $code=$LASTEXITCODE
    $output | Set-Content (Join-Path $dir "$Name.txt")
    return @{Text=$output;Code=$code}
}
$boot=Capture 'boot' @('shell','getprop','sys.boot_completed')
if($boot.Text.Trim() -ne '1'){throw 'Android not fully booted'}
$package=Capture 'package' @('shell','dumpsys','package',$pkg)
if($package.Text -notmatch 'Package \[com\.spenmer\.tripguard\.acceptance\]'){throw 'Acceptance package not installed'}
Capture 'initial-activity' @('shell','dumpsys','activity','activities') | Out-Null
Capture 'initial-cpu' @('shell','dumpsys','cpuinfo') | Out-Null
Capture 'initial-memory' @('shell','cat','/proc/meminfo') | Out-Null
$results=@()
for($i=1;$i -le $Samples;$i++){
    $stop=Capture "stop-$i" @('shell','am','force-stop',$pkg)
    if($stop.Code -ne 0){throw 'Force-stop failed'}
    Start-Sleep -Seconds 3
    $start=Capture "start-$i" @('shell','am','start','-W','-n',$component)
    $ok=$start.Code -eq 0 -and $start.Text -match '(?m)^Status:\s*ok\s*$'
    $ms=$null
    if($start.Text -match '(?m)^TotalTime:\s*(\d+)\s*$'){$ms=[int]$Matches[1]}
    $activity=Capture "activity-$i" @('shell','dumpsys','activity','activities')
    $foreground=($activity.Text -split '\r?\n' | Where-Object {$_ -match 'mResumedActivity|topResumedActivity'}) -match 'com\.spenmer\.tripguard\.acceptance'
    Capture "exit-info-$i" @('shell','dumpsys','activity','exit-info',$pkg) | Out-Null
    Capture "crash-$i" @('logcat','-d','-b','crash','-t','150') | Out-Null
    Capture "system-events-$i" @('logcat','-d','-b','events','-t','300','-s','am_anr','am_crash','am_activity_launch_time','wm_activity_launch_time') | Out-Null
    Capture "cpu-$i" @('shell','dumpsys','cpuinfo') | Out-Null
    Capture "mem-$i" @('shell','dumpsys','meminfo',$pkg) | Out-Null
    $results += [pscustomobject]@{Sample=$i;LaunchOk=$ok;Foreground=[bool]$foreground;TotalTimeMs=$ms}
    Write-Host "SAMPLE=$i LAUNCH_OK=$ok FOREGROUND=$([bool]$foreground) TOTAL_MS=$ms"
    if(!$ok -or !$foreground){break}
}
$results | ConvertTo-Json -Depth 4 | Set-Content (Join-Path $dir 'samples.json')
$valid=@($results|Where-Object {$_.LaunchOk -and $_.Foreground -and $null -ne $_.TotalTimeMs})
if($valid.Count -eq $Samples){
    $sorted=@($valid.TotalTimeMs|Sort-Object)
    $median=if($sorted.Count%2){$sorted[[int][Math]::Floor($sorted.Count/2)]}else{($sorted[$sorted.Count/2-1]+$sorted[$sorted.Count/2])/2}
    Write-Host "ACCEPTANCE_COLD_MEDIAN_MS=$median MAX_MS=$($sorted[-1])"
    Write-Host 'STARTUP=MEASURED_NOT_REAL_DEVICE_QUALIFIED'
}else{Write-Host 'STARTUP=BLOCKED_DIAGNOSTICS_CAPTURED'}
Write-Host "EVIDENCE=$dir"
Write-Host 'DATA_WIPE=NO'
Write-Host 'NO_REBUILD_OR_REGRESSION=YES'
Write-Host 'Review diagnostic logs for sensitive information before sharing; do not upload unrelated crash records.'
Set-Location $Repo
