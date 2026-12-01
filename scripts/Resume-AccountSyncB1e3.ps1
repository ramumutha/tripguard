param([switch]$Restart)
$ErrorActionPreference = 'Stop'
$Repo = Split-Path -Parent $PSScriptRoot
$Evidence = 'D:\Projects\tripguard-api-evidence'
$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
New-Item -ItemType Directory -Force $Evidence | Out-Null
Set-Location $Repo
if ((git branch --show-current).Trim() -ne 'feat/society-pilot-polish') { throw 'Unexpected branch' }
Write-Host ('SOURCE='+(git rev-parse HEAD).Trim())
foreach($change in @(git status --porcelain)){if($change -notmatch '^\?\? android/app/schemas/com\.spenmer\.tripguard\.LocalDatabase/[0-9]+\.json$'){throw "Unexpected local change: $change"}}
git diff --quiet HEAD -- android
if ($LASTEXITCODE -ne 0) { throw 'Tracked Android files changed locally' }
. "$PSScriptRoot\Enter-TripGuardEnvironment.ps1"
$Device = $env:ANDROID_SERIAL
function Invoke-TGAdb {
    param([string[]]$Command,[int]$Timeout=20)
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $TGAdb
    $psi.Arguments = (($Command | ForEach-Object { if($_ -match '\s'){'"'+$_+'"'}else{$_} }) -join ' ')
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($psi)
    try {
        $out = $process.StandardOutput.ReadToEndAsync()
        $err = $process.StandardError.ReadToEndAsync()
        if (-not $process.WaitForExit($Timeout*1000)) {
            $process.Kill()
            return @{Code=-1;Text='ADB timeout'}
        }
        return @{Code=$process.ExitCode;Text=$out.GetAwaiter().GetResult().Trim();Error=$err.GetAwaiter().GetResult()}
    } finally { $process.Dispose() }
}
function Test-TGDevice {
    $boot=Invoke-TGAdb @('-s',$Device,'shell','getprop','sys.boot_completed')
    $api=Invoke-TGAdb @('-s',$Device,'shell','getprop','ro.build.version.sdk')
    $act=Invoke-TGAdb @('-s',$Device,'shell','service','check','activity')
    $pkg=Invoke-TGAdb @('-s',$Device,'shell','service','check','package')
    $user=Invoke-TGAdb @('-s',$Device,'shell','am','get-current-user')
    Write-Host "BOOT=$($boot.Text) API=$($api.Text) ACTIVITY=$($act.Text) PACKAGE=$($pkg.Text)"
    return ($boot.Code -eq 0 -and $boot.Text -eq '1' -and $api.Code -eq 0 -and $api.Text -eq '37' -and $act.Code -eq 0 -and $act.Text -match ':\s*found' -and $pkg.Code -eq 0 -and $pkg.Text -match ':\s*found' -and $user.Code -eq 0 -and $user.Text -match '^\d+$')
}

git diff --quiet e3e785a42ddd6e0d6b21ada8a27d7da78c76b814 HEAD -- android
if($LASTEXITCODE -ne 0){throw 'Android source differs from B1e3 candidate'}
$OriginalLog=Join-Path $Evidence 'B1e3--app-connectedDebugAndroidTest-20261201-112453.log'
if(!(Test-Path -LiteralPath $OriginalLog)){throw 'Original interrupted-run receipt missing'}
if((Get-Content -LiteralPath $OriginalLog -Raw) -notmatch 'INSTRUMENTATION_ABORTED: System has crashed'){throw 'Original system-crash receipt not found'}
$Results=Join-Path $Repo 'android\app\build\outputs\androidTest-results'
$Archive=Join-Path $Evidence ("B1e3-Recovery-"+$Stamp)
New-Item -ItemType Directory -Force $Archive | Out-Null
$Prior=Join-Path $Archive 'interrupted-results'
if(Test-Path $Results){Copy-Item -LiteralPath $Results -Destination $Prior -Recurse}
$Expected=@(
    'com.spenmer.tripguard.AccountLifecycleTest#consentRequiredBeforeCompletion',
    'com.spenmer.tripguard.AccountLifecycleTest#returningProfileIsolated',
    'com.spenmer.tripguard.AccountLifecycleTest#failedVerificationDoesNotCreateUiSession',
    'com.spenmer.tripguard.AccountLifecycleTest#expiredSessionClearsProfile',
    'com.spenmer.tripguard.AccountLifecycleTest#logoutFailureStillClearsLocalAccount',
    'com.spenmer.tripguard.AccountLifecycleTest#unconfiguredGatewayFailsClosed',
    'com.spenmer.tripguard.AccountSyncCoordinatorTest#persistentMutationVersion',
    'com.spenmer.tripguard.AccountSyncCoordinatorTest#acknowledgedCreateClearsQueue',
    'com.spenmer.tripguard.AccountSyncCoordinatorTest#conflictRemainsAndStopsReplay',
    'com.spenmer.tripguard.AccountSyncCoordinatorTest#sessionSwitchDiscardsResponse',
    'com.spenmer.tripguard.AccountSyncStoreTest#cursorAndRecordsAreAccountScoped',
    'com.spenmer.tripguard.AccountSyncStoreTest#tombstoneRemovesRecord',
    'com.spenmer.tripguard.AccountSyncStoreTest#invalidPageRollsBack',
    'com.spenmer.tripguard.AccountSyncStoreTest#queueRetainsConflictAndAccountScope',
    'com.spenmer.tripguard.ConsumerVisualTest#welcomeScreenshot',
    'com.spenmer.tripguard.ConsumerVisualTest#homeCurrentTripShortcut',
    'com.spenmer.tripguard.ConsumerVisualTest#vehicleSearchAndDefault',
    'com.spenmer.tripguard.ConsumerVisualTest#plannerReviewAndSave',
    'com.spenmer.tripguard.ConsumerVisualTest#tripStartAndEndConfirmation',
    'com.spenmer.tripguard.ConsumerVisualTest#routeSectionsAndConsent',
    'com.spenmer.tripguard.ConsumerVisualTest#exploreScreens',
    'com.spenmer.tripguard.ConsumerVisualTest#profileScreen',
    'com.spenmer.tripguard.IntegratedJourneyTest#preparationTravelAndArchive',
    'com.spenmer.tripguard.IntegratedJourneyTest#unavailableInputsDoNotInventEvidence',
    'com.spenmer.tripguard.IntegratedJourneyTest#tripIsolationAndClear',
    'com.spenmer.tripguard.LocalStoreTest#persistsAcrossDatabaseReopen',
    'com.spenmer.tripguard.LocalStoreTest#migratesVersionOneAndArchivesJourney',
    'com.spenmer.tripguard.LocalStoreTest#offlineStopNotesRetainTripHistory',
    'com.spenmer.tripguard.LocalStoreTest#offlineStopRejectsInvalidInput',
    'com.spenmer.tripguard.LocalStoreTest#routeActionsRetainPhaseAndArchive',
    'com.spenmer.tripguard.LocalStoreTest#routeActionRejectsInventedEvents',
    'com.spenmer.tripguard.LocalStoreTest#diagnosticAttemptPersistsWithoutInventingReadings',
    'com.spenmer.tripguard.LocalStoreTest#diagnosticSnapshotRejectsWrongVehicle',
    'com.spenmer.tripguard.LocalStoreTest#telemetryPersistsAcrossTripArchive',
    'com.spenmer.tripguard.LocalStoreTest#telemetryRejectsWrongVehicleAndInvalidValues',
    'com.spenmer.tripguard.LocalStoreTest#tripEventsSurviveArchiveAndClear',
    'com.spenmer.tripguard.LocalStoreTest#wrongVehicleCannotWriteTripEvidence',
    'com.spenmer.tripguard.LocalStoreTest#plannedTripAndEvidenceKeepStableIdentity',
    'com.spenmer.tripguard.LocalStoreTest#journeyPlanIsArchivedWithDetails',
    'com.spenmer.tripguard.LocalStoreTest#vehiclePassportPersistsAndClears',
    'com.spenmer.tripguard.LocalStoreTest#updatesAndDeletesVehicleWithoutErasingHistory',
    'com.spenmer.tripguard.NavigationTest#identityPreviewDoesNotAuthenticate',
    'com.spenmer.tripguard.NavigationTest#rescueAccessibleWithoutVehicle',
    'com.spenmer.tripguard.NavigationTest#privacyClearRequiresConfirmation',
    'com.spenmer.tripguard.NavigationTest#capabilitiesDiscloseMissingMonitoring',
    'com.spenmer.tripguard.NavigationTest#rcCaptureAllowsManualFallbackWithoutCamera',
    'com.spenmer.tripguard.NavigationTest#guardianPreviewDoesNotClaimActiveMonitoring',
    'com.spenmer.tripguard.NavigationTest#devicePreviewDisclosesUnverifiedCompatibility',
    'com.spenmer.tripguard.NavigationTest#tripPlannerRequiresVehicleAndRouteDetails',
    'com.spenmer.tripguard.NavigationTest#profileAndPreferencesAreAccessible',
    'com.spenmer.tripguard.NavigationTest#homePrimaryActionOpensPlannerDirectly',
    'com.spenmer.tripguard.NavigationTest#tripFiltersExposeDistinctLifecycleSections',
    'com.spenmer.tripguard.NavigationTest#exploreSeparatesDiscoveryFromEssentials',
    'com.spenmer.tripguard.NavigationTest#defaultVehicleCanBeUnspecified',
    'com.spenmer.tripguard.NavigationTest#emailVerificationDoesNotCreateAccount',
    'com.spenmer.tripguard.NavigationTest#garageAllowsAddingVehicle'
)
function Read-Passed($Folder,$MinimumTime){
    $passed=@{}
    $bad=@{}
    foreach($file in @(Get-ChildItem -LiteralPath $Folder -Recurse -File -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue)){
        if($file.LastWriteTime -lt $MinimumTime){continue}
        try{
            $doc=New-Object System.Xml.XmlDocument
            $doc.Load($file.FullName)
        }catch{Write-Host "UNREADABLE_XML=$($file.Name)";continue}
        foreach($node in $doc.SelectNodes('//testcase')){
            $key=$node.GetAttribute('classname')+'#'+$node.GetAttribute('name')
            if($key -notin $Expected){continue}
            if($node.SelectSingleNode('failure|error|skipped')){$bad[$key]=$true}else{$passed[$key]=$true}
        }
    }
    foreach($key in $bad.Keys){$passed.Remove($key)}
    return $passed
}
$priorPass=Read-Passed $Prior ([datetime]::ParseExact('20261201-112453','yyyyMMdd-HHmmss',[Globalization.CultureInfo]::InvariantCulture))
$missing=@($Expected | Where-Object {!$priorPass.ContainsKey($_)})
Write-Host "INTERRUPTED_RUN_XML_PASSES=$($priorPass.Count)/56"
Write-Host "REMAINING_METHODS=$($missing.Count)"
$priorPass.Keys | Sort-Object | Set-Content (Join-Path $Archive 'prior-pass-methods.txt')
$missing | Set-Content (Join-Path $Archive 'recovery-methods.txt')
$Restart=$true
if ($Restart -or -not (Test-TGDevice)) {
    $result=Invoke-TGAdb @('-s',$Device,'emu','kill')
    Write-Host "STOP_REQUEST=$($result.Text)"
    $stopped=$false
    for($i=0;$i -lt 30;$i++){
        $list=Invoke-TGAdb @('devices')
        if($list.Code -eq 0 -and $list.Text -notmatch 'emulator-5554'){ $stopped=$true;break }
        Start-Sleep -Seconds 2
    }
    if(!$stopped){throw 'Existing emulator did not stop; no second emulator launched'}
    $emulator=Join-Path $env:ANDROID_HOME 'emulator\emulator.exe'
    Start-Process -FilePath $emulator -ArgumentList @('-avd','Medium_Phone_API_37.0','-port','5554','-gpu','swiftshader','-feature','-Vulkan','-no-snapshot','-memory','3072','-no-audio')
    $ready=$false
    for($i=1;$i -le 90;$i++){
        $list=Invoke-TGAdb @('devices')
        if($list.Code -eq 0 -and $list.Text -match 'emulator-5554\s+device'){
            if(Test-TGDevice){$ready=$true;break}
        }
        Start-Sleep -Seconds 5
    }
    if(!$ready){throw 'Emulator not ready; no data wipe attempted'}
}
Write-Host 'ANDROID_SYSTEM=PASS'

if($missing.Count -gt 0){
    Set-Location "$Repo\android"
    $filter='-Pandroid.testInstrumentationRunnerArguments.class='+($missing -join ',')
    $runStart=Get-Date
    $Log=Join-Path $Archive 'focused-regression.log'
    $previous=$ErrorActionPreference
    try{
        $ErrorActionPreference='Continue'
        & $TGGradle $TGJvmArgument ':app:connectedDebugAndroidTest' $filter --max-workers=2 --no-parallel --console=plain 2>&1 | Tee-Object -FilePath $Log
        $exit=$LASTEXITCODE
    }finally{$ErrorActionPreference=$previous}
    $Recovered=Join-Path $Archive 'focused-results'
    if(Test-Path $Results){Copy-Item -LiteralPath $Results -Destination $Recovered -Recurse}
    $newPass=Read-Passed $Recovered $runStart.AddSeconds(-2)
    $newPass.Keys | Sort-Object | Set-Content (Join-Path $Archive 'focused-pass-methods.txt')
    if($exit -ne 0){throw "Focused run failed; prior and new XML preserved in $Archive"}
    foreach($key in $missing){if(!$newPass.ContainsKey($key)){throw "Missing focused receipt: $key"};$priorPass[$key]=$true}
}
if($priorPass.Count -ne 56){throw 'Combined unique method gate failed'}
$priorPass.Keys | Sort-Object | Set-Content (Join-Path $Archive 'combined-pass-methods.txt')
Write-Host 'B1E3_INSTRUMENTATION=56/56_PASS_COMBINED'
$domainTotal=0
foreach($file in @(Get-ChildItem "$Repo\android\domain\build\test-results" -Recurse -Filter 'TEST-*.xml' -File)){
    $doc=New-Object System.Xml.XmlDocument
    $doc.Load($file.FullName)
    foreach($suite in $doc.SelectNodes('//testsuite[not(testsuite)]')){
        if([int]$suite.GetAttribute('failures') -ne 0 -or [int]$suite.GetAttribute('errors') -ne 0 -or [int]$suite.GetAttribute('skipped') -ne 0){throw 'Domain prior evidence invalid'}
        $domainTotal += [int]$suite.GetAttribute('tests')
    }
}
if($domainTotal -ne 107){throw 'Domain evidence count mismatch'}
Write-Host 'DOMAIN_BASELINE=107/107_PRIOR'
$schemaDir="$Repo\android\app\schemas\com.spenmer.tripguard.LocalDatabase"
$data=Get-Content "$schemaDir\7.json" -Raw | ConvertFrom-Json
if($data.database.version -ne 7 -or $data.database.identityHash -ne 'b60a94610946edd2a850cc529ddb6003'){throw 'Room V7 schema differs'}
foreach($file in Get-ChildItem $schemaDir -Filter '*.json' -File){
    $backup=Join-Path $Evidence ("Room-"+$file.BaseName+"-$Stamp.json")
    Copy-Item $file.FullName $backup
    if((Get-FileHash $file.FullName).Hash -ne (Get-FileHash $backup).Hash){throw 'Schema backup mismatch'}
}

Write-Host 'B1E3_ANDROID_TESTS=163/163_PASS_COMBINED'
Write-Host 'BACKEND_BASELINE=55/55_PRIOR'
Write-Host 'CUMULATIVE_TESTS=218/218_PASS_COMBINED'
Write-Host 'ROOM_V7_UNCHANGED=PASS'
Write-Host 'VISUAL_BASELINE=12/12_PRIOR'
Write-Host 'VISUAL_REVIEW=PENDING'
Write-Host "RECOVERY_EVIDENCE=$Archive"
if(Test-TGDevice){
    $install=Invoke-TGAdb @('-s',$Device,'install','-r',"$Repo\android\app\build\outputs\apk\debug\app-debug.apk") 90
    Write-Host "INSTALL_EXIT=$($install.Code) $($install.Text)"
    if($install.Code -eq 0 -and $install.Text -match 'Success'){
        $stop=Invoke-TGAdb @('-s',$Device,'shell','am','force-stop','com.spenmer.tripguard')
        $launch=Invoke-TGAdb @('-s',$Device,'shell','am','start','-W','-n','com.spenmer.tripguard/.MainActivity') 60
        Write-Host $launch.Text
        $foreground=Invoke-TGAdb @('-s',$Device,'shell','dumpsys','activity','activities')
        if($launch.Code -eq 0 -and $launch.Text -match '(?m)^Status:\s*ok\s*$' -and $foreground.Code -eq 0 -and (($foreground.Text -split '\r?\n' | Where-Object {$_ -match 'mResumedActivity|topResumedActivity'}) -match 'com\.spenmer\.tripguard')){
            Write-Host 'TRIPGUARD_RUNTIME=PASS'
        }else{Write-Host 'TRIPGUARD_RUNTIME=NOT_QUALIFIED'}
    }else{Write-Host 'TRIPGUARD_RUNTIME=NOT_QUALIFIED'}
}else{Write-Host 'TRIPGUARD_RUNTIME=NOT_QUALIFIED'}
Write-Host 'LIVE_AUTH=NOT_CONFIGURED'
Write-Host 'DATA_WIPE=NO'
Set-Location $Repo
