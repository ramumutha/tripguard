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
Read-TGTests DOMAIN "$Repo\android\domain\build\test-results" 107
Write-Host 'PRIOR_DOMAIN_EVIDENCE=107/107_PASS'
Set-Location "$Repo\android"
foreach($task in @(':app:assembleDebug',':app:lintDebug')){
    $log=Join-Path $Evidence ("B1e2-Resume-"+$task.Replace(':','-')+"-$Stamp.log")
    $previous=$ErrorActionPreference
    try{
        $ErrorActionPreference='Continue'
        & $TGGradle $TGJvmArgument $task --max-workers=2 --no-parallel --console=plain 2>&1 | Tee-Object -FilePath $log
        $exit=$LASTEXITCODE
    }finally{$ErrorActionPreference=$previous}
    if($exit -ne 0){throw "$task failed; see $log"}
}
Read-TGTests DOMAIN "$Repo\android\domain\build\test-results" 107
$schemaDir="$Repo\android\app\schemas\com.spenmer.tripguard.LocalDatabase"
$data=Get-Content "$schemaDir\7.json" -Raw | ConvertFrom-Json
if($data.database.version -ne 7 -or $data.database.identityHash -ne 'b60a94610946edd2a850cc529ddb6003'){throw 'Room V7 schema differs'}
foreach($file in Get-ChildItem $schemaDir -Filter '*.json' -File){
    $backup=Join-Path $Evidence ("Room-"+$file.BaseName+"-$Stamp.json")
    Copy-Item $file.FullName $backup
    if((Get-FileHash $file.FullName).Hash -ne (Get-FileHash $backup).Hash){throw 'Schema backup mismatch'}
}

Write-Host 'B1E2_DOMAIN_TESTS=107/107_PASS'
Write-Host 'INSTRUMENTATION_BASELINE=48/48_PRIOR'
Write-Host 'BACKEND_BASELINE=55/55_PRIOR'
Write-Host 'ROOM_V7_UNCHANGED=PASS'
Write-Host 'LIVE_AUTH=NOT_CONFIGURED'
Set-Location $Repo
