param([string]$RunId='77fa321337b44c09a5e6674b95fb79bb')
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

if($RunId -notmatch '^[a-f0-9]{32}$'){throw 'Invalid screenshot run ID'}
if(-not (Test-TGDevice)){throw 'Emulator unavailable; preserve evidence and recover existing AVD without wipe'}
$Visual=Join-Path $Evidence ("U3-Recovered-"+$Stamp)
New-Item -ItemType Directory -Force $Visual | Out-Null
$Names=@('01-welcome','02-home-active','03-vehicles','04-planner','05-trips-planned','06-trips-active','07-route','08-stops','09-diagnostics','10-explore-discover','11-explore-essentials','12-profile')
$Package='com.spenmer.tripguard'
$dirs=@("files/u3-visual/$RunId","files/u3-visual/standalone")
$Remote=$null
foreach($dir in $dirs){
    $probe=Invoke-TGAdb @('-s',$Device,'shell','run-as',$Package,'ls','-l',$dir) 60
    Write-Host "PROBE=$dir EXIT=$($probe.Code) TEXT=$($probe.Text) ERROR=$($probe.Error)"
    if($probe.Code -eq 0 -and $probe.Text -match '01-welcome\.png'){
        if($dir -like '*/standalone'){Write-Host 'STANDALONE_FOUND=YES; provenance not established; not using';continue}
        $Remote=$dir;break
    }
}
if(!$Remote){throw 'Run-specific screenshot directory unavailable; no rerun or data reset attempted'}
foreach($name in $Names){
    $out=Join-Path $Visual ($name+'.png')
    # ASCII base64 avoids binary corruption and exposes remote shell failures.
    $result=Invoke-TGAdb @('-s',$Device,'shell','run-as',$Package,'base64',"$Remote/$name.png") 90
    if($result.Code -ne 0){throw "Export failed: $name $($result.Text) $($result.Error)"}
    try{$bytes=[Convert]::FromBase64String(($result.Text -replace '\s',''))}
    catch{throw "Invalid base64 for $name : $($result.Text.Substring(0,[Math]::Min(200,$result.Text.Length)))"}
    if($bytes.Length -lt 100 -or [BitConverter]::ToString($bytes,0,8) -ne '89-50-4E-47-0D-0A-1A-0A'){throw "Invalid PNG $name bytes=$($bytes.Length)"}
    [System.IO.File]::WriteAllBytes($out,$bytes)
    Write-Host "PNG_EXPORTED=$name BYTES=$($bytes.Length)"
}
Compress-Archive -Path "$Visual\*.png" -DestinationPath "$Visual.zip"
Write-Host 'U3_SCREENSHOTS=12/12_EXPORTED'
Write-Host "U3_VISUAL_ZIP=$Visual.zip"
Write-Host 'U3_VISUAL_REVIEW=PENDING'
# Runtime verification is independent of export and does not rebuild or reinstall.
$stop=Invoke-TGAdb @('-s',$Device,'shell','am','force-stop',$Package) 30
if($stop.Code -ne 0){throw "Force-stop failed: $($stop.Text) $($stop.Error)"}
$launch=Invoke-TGAdb @('-s',$Device,'shell','am','start','-W','-n',"$Package/.MainActivity") 90
Write-Host $launch.Text
if($launch.Code -ne 0 -or $launch.Text -notmatch 'Status:\s*ok'){throw 'Launch not verified; screenshots retained'}
Start-Sleep -Seconds 5
$foreground=Invoke-TGAdb @('-s',$Device,'shell','dumpsys','activity','activities') 60
if($foreground.Code -ne 0 -or -not (($foreground.Text -split '\r?\n' | Where-Object {$_ -match 'mResumedActivity|topResumedActivity'}) -match 'com\.spenmer\.tripguard')){throw 'Foreground not verified'}
Write-Host 'TRIPGUARD_RUNTIME=PASS'
Write-Host 'TESTS_RERUN=0'
Write-Host 'DATA_WIPE=NO'
Set-Location $Repo
