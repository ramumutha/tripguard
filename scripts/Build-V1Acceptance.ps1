param([switch]$Install,[ValidateRange(1,10)][int]$StartupSamples=5)
$ErrorActionPreference='Stop'
$Repo=Split-Path -Parent $PSScriptRoot
Set-Location $Repo
if((git branch --show-current).Trim() -ne 'feat/core-completion'){throw 'Unexpected branch'}
. "$PSScriptRoot\Enter-TripGuardEnvironment.ps1"
$Evidence='D:\Projects\tripguard-api-evidence'
$Stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
New-Item -ItemType Directory -Force $Evidence | Out-Null
Set-Location "$Repo\android"
foreach($task in @(':app:assembleAcceptance',':app:lintAcceptance',':app:bundleRelease')){
    $previous=$ErrorActionPreference
    try{
        $ErrorActionPreference='Continue'
        & $TGGradle $TGJvmArgument $task --max-workers=2 --no-parallel --console=plain 2>&1 | Tee-Object -FilePath (Join-Path $Evidence ("V1Acceptance-"+$task.Replace(':','-')+"-$Stamp.log"))
        $exit=$LASTEXITCODE
    }finally{$ErrorActionPreference=$previous}
    if($exit -ne 0){throw "Acceptance build task failed: $task"}
}
$apk=Join-Path $Repo 'android\app\build\outputs\apk\acceptance\app-acceptance.apk'
if(!(Test-Path $apk)){throw 'Acceptance APK missing'}
$copy=Join-Path $Evidence "TripGuard-V1-Acceptance-$Stamp.apk"
Copy-Item -LiteralPath $apk -Destination $copy
Write-Host "ACCEPTANCE_APK=$copy"
Write-Host ("ACCEPTANCE_SHA256="+(Get-FileHash $copy -Algorithm SHA256).Hash)
Write-Host 'ACCEPTANCE_SIGNING=DEBUG_KEY_TEST_ONLY'
Write-Host 'RELEASE_BUNDLE=BUILT_NOT_PRODUCTION_SIGNED'
if($Install){
    $device=$env:ANDROID_SERIAL
    if(!$device){throw 'No selected device'}
    & $TGAdb -s $device install -r $copy
    if($LASTEXITCODE -ne 0){throw 'Acceptance install failed; no uninstall or wipe attempted'}
    $dump=(& $TGAdb -s $device shell dumpsys package com.spenmer.tripguard.acceptance | Out-String)
    if($LASTEXITCODE -ne 0 -or $dump -notmatch 'com\.spenmer\.tripguard\.acceptance' -or $dump -match '(?m)^\s*(?:pkgFlags|flags)=\[[^\]]*\bDEBUGGABLE\b'){throw 'Acceptance package not qualified'}
    & $TGAdb -s $device shell am force-stop com.spenmer.tripguard.acceptance
    $launch=(& $TGAdb -s $device shell am start -W -n com.spenmer.tripguard.acceptance/com.spenmer.tripguard.MainActivity | Out-String)
    Write-Host $launch
    if($LASTEXITCODE -ne 0 -or $launch -notmatch '(?m)^Status:\s*ok\s*$'){throw 'Acceptance launch failed'}
    Write-Host 'ACCEPTANCE_INSTALL_AND_LAUNCH=PASS'
    $samples=@()
    for($i=1;$i -le $StartupSamples;$i++){
        & $TGAdb -s $device shell am force-stop com.spenmer.tripguard.acceptance
        if($LASTEXITCODE -ne 0){throw 'Force-stop failed'}
        Start-Sleep -Seconds 2
        $result=(& $TGAdb -s $device shell am start -W -n com.spenmer.tripguard.acceptance/com.spenmer.tripguard.MainActivity | Out-String)
        if($LASTEXITCODE -ne 0 -or $result -notmatch '(?m)^Status:\s*ok\s*$' -or $result -notmatch '(?m)^TotalTime:\s*(\d+)\s*$'){throw 'Startup sample unavailable'}
        $ms=[int]$Matches[1]
        $samples+=$ms
        Write-Host "ACCEPTANCE_COLD_SAMPLE_${i}_MS=$ms"
    }
    $ordered=@($samples|Sort-Object)
    $median=if($ordered.Count%2 -eq 1){$ordered[[int][Math]::Floor($ordered.Count/2)]}else{($ordered[$ordered.Count/2-1]+$ordered[$ordered.Count/2])/2}
    Write-Host "ACCEPTANCE_COLD_MEDIAN_MS=$median"
    Write-Host "ACCEPTANCE_COLD_MAX_MS=$($ordered[-1])"
    [pscustomobject]@{Source=(git rev-parse HEAD).Trim();Device=$device;SamplesMs=$samples;MedianMs=$median;MaximumMs=$ordered[-1];Scope='am start -W, not fully drawn'} | ConvertTo-Json | Set-Content (Join-Path $Evidence "V1Startup-$Stamp.json")
    Write-Host 'STARTUP_PERFORMANCE=MEASURED_NOT_QUALIFIED'
}
Write-Host 'MANUAL_ACCEPTANCE=PENDING'
Write-Host 'DATA_WIPE=NO'
Set-Location $Repo
