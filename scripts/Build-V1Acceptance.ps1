param([switch]$Install)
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
}
Write-Host 'MANUAL_ACCEPTANCE=PENDING'
Write-Host 'DATA_WIPE=NO'
Set-Location $Repo
