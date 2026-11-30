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
    $psi.Arguments = ($Command -join ' ')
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
function Read-TGTests($Name,$Folder,$Expected){
    $total=0;$failed=0;$skipped=0
    foreach($file in @(Get-ChildItem $Folder -Recurse -Filter 'TEST-*.xml' -File)){
        $doc=New-Object System.Xml.XmlDocument
        $doc.Load($file.FullName)
        foreach($suite in $doc.SelectNodes('//testsuite[not(testsuite)]')){
            $total += [int]$suite.GetAttribute('tests')
            $failed += [int]$suite.GetAttribute('failures') + [int]$suite.GetAttribute('errors')
            $skipped += [int]$suite.GetAttribute('skipped')
        }
    }
    Write-Host "$($Name)_TOTAL=$total PASSED=$($total-$failed-$skipped) FAILED=$failed SKIPPED=$skipped"
    if($total -ne $Expected -or $failed -ne 0 -or $skipped -ne 0){throw "$Name test evidence gate failed"}
}
Read-TGTests DOMAIN "$Repo\android\domain\build\test-results" 79
$Prior=Join-Path $Evidence ("U3-Prior-XML-"+$Stamp)
$ResultFolder="$Repo\android\app\build\outputs\androidTest-results"
Copy-Item $ResultFolder $Prior -Recurse
$priorCases=@(Get-ChildItem $Prior -Recurse -Filter 'TEST-*.xml' -File | ForEach-Object {
    $doc=New-Object System.Xml.XmlDocument
    $doc.Load($_.FullName)
    $doc.SelectNodes('//testcase') | ForEach-Object { $_ }
})
$unaffected=@($priorCases | Where-Object {$_.classname -ne 'com.spenmer.tripguard.ConsumerVisualTest'})
if($priorCases.Count -ne 42 -or $unaffected.Count -ne 34 -or @($unaffected | Where-Object {$_.SelectSingleNode('failure|error|skipped')}).Count -ne 0){throw 'Prior instrumentation evidence gate failed'}
Write-Host 'PRIOR_UNAFFECTED_INSTRUMENTATION=34/34_PASS'
$RunId=[Guid]::NewGuid().ToString('N')
Write-Host "U3_SCREENSHOT_RUN=$RunId"
# The instrumentation runner creates its own unique evidence directory after APK installation.
# Do not require the target package to be installed before Gradle runs.
Set-Location "$Repo\android"
$log=Join-Path $Evidence ("U3-Recovery-"+$Stamp+".log")
$previous=$ErrorActionPreference
try{
    $ErrorActionPreference='Continue'
    & $TGGradle $TGJvmArgument :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.spenmer.tripguard.ConsumerVisualTest' "-Pandroid.testInstrumentationRunnerArguments.u3RunId=$RunId" --max-workers=2 --no-parallel --console=plain 2>&1 | Tee-Object -FilePath $log
    $exit=$LASTEXITCODE
}finally{$ErrorActionPreference=$previous}
if($exit -ne 0){throw "Focused visual tests failed; see $log"}
Read-TGTests VISUAL_INSTRUMENTATION $ResultFolder 8
Write-Host 'COMBINED_INSTRUMENTATION=42/42_PASS'

$schemaDir="$Repo\android\app\schemas\com.spenmer.tripguard.LocalDatabase"
$data=Get-Content "$schemaDir\7.json" -Raw | ConvertFrom-Json
if($data.database.version -ne 7 -or $data.database.identityHash -ne 'b60a94610946edd2a850cc529ddb6003'){throw 'Room V7 schema differs'}
foreach($file in Get-ChildItem $schemaDir -Filter '*.json' -File){
    $backup=Join-Path $Evidence ("Room-"+$file.BaseName+"-$Stamp.json")
    Copy-Item $file.FullName $backup
    if((Get-FileHash $file.FullName).Hash -ne (Get-FileHash $backup).Hash){throw 'Schema backup mismatch'}
}
if(-not (Test-TGDevice)){throw 'Emulator degraded after test gate; preserve regression evidence'}
& $TGAdb -s $Device install -r "$Repo\android\app\build\outputs\apk\debug\app-debug.apk"
if($LASTEXITCODE -ne 0){throw 'APK installation failed'}
& $TGAdb -s $Device shell am force-stop com.spenmer.tripguard
& $TGAdb -s $Device shell am start -W -n com.spenmer.tripguard/.MainActivity
if($LASTEXITCODE -ne 0){throw 'Launch failed'}
Start-Sleep -Seconds 5
$foreground=Invoke-TGAdb @('-s',$Device,'shell','dumpsys','activity','activities')
if($foreground.Code -ne 0 -or -not (($foreground.Text -split '\r?\n' | Where-Object {$_ -match 'mResumedActivity|topResumedActivity'}) -match 'com\.spenmer\.tripguard')){throw 'Foreground not verified'}

$Visual=Join-Path $Evidence ("U3-Visual-"+$Stamp)
New-Item -ItemType Directory -Force $Visual | Out-Null
$Names=@('01-welcome','02-home-active','03-vehicles','04-planner','05-trips-planned','06-trips-active','07-route','08-stops','09-diagnostics','10-explore-discover','11-explore-essentials','12-profile')
foreach($name in $Names){
    $out=Join-Path $Visual ($name+'.png')
    $psi=New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName=$TGAdb
    $psi.Arguments="-s $Device exec-out run-as com.spenmer.tripguard cat files/u3-visual/$RunId/$name.png"
    $psi.UseShellExecute=$false
    $psi.RedirectStandardOutput=$true
    $psi.RedirectStandardError=$true
    $proc=[System.Diagnostics.Process]::Start($psi)
    $stream=[System.IO.File]::Create($out)
    try{
        $copy=$proc.StandardOutput.BaseStream.CopyToAsync($stream)
        $err=$proc.StandardError.ReadToEndAsync()
        if(-not $proc.WaitForExit(30*1000)){$proc.Kill();throw "Screenshot export timed out: $name"}
        $copy.GetAwaiter().GetResult()
        if($proc.ExitCode -ne 0){throw "Screenshot export failed: $name $($err.GetAwaiter().GetResult())"}
    }finally{$stream.Dispose();$proc.Dispose()}
    $bytes=[System.IO.File]::ReadAllBytes($out)
    if($bytes.Length -lt 100 -or [BitConverter]::ToString($bytes,0,8) -ne '89-50-4E-47-0D-0A-1A-0A'){throw "Invalid PNG: $name"}
}
Write-Host "U3_SCREENSHOTS=12/12_EXPORTED"
Write-Host "U3_VISUAL_REVIEW=PENDING"
Write-Host "U3_VISUAL_FOLDER=$Visual"
$Zip="$Visual.zip"
Compress-Archive -Path "$Visual\*.png" -DestinationPath $Zip
Write-Host "U3_VISUAL_ZIP=$Zip"

Write-Host 'U3_COMBINED_TESTS=121/121_PASS'
Write-Host 'ROOM_V7_UNCHANGED=PASS'
Write-Host 'TRIPGUARD_RUNTIME=PASS'
Write-Host 'DATA_WIPE=NO'
Set-Location $Repo
