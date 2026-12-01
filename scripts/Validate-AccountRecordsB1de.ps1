param([switch]$InstallDependencies)
$ErrorActionPreference='Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
if((git branch --show-current).Trim() -ne 'feat/society-pilot-polish'){throw 'Unexpected branch'}
Write-Host ('SOURCE='+(git rev-parse HEAD).Trim())
. "$PSScriptRoot\Enter-TripGuardBackendEnvironment.ps1" -InstallDependencies:$InstallDependencies
$Evidence='D:\Projects\tripguard-api-evidence'
New-Item -ItemType Directory -Force $Evidence | Out-Null
$Stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$Log=Join-Path $Evidence "B1de-Backend-$Stamp.log"
$previous=$ErrorActionPreference
try{
    $ErrorActionPreference='Continue'
    & $TGBackendPython -m unittest discover -s tests -p 'test_*.py' -v 2>&1 | Tee-Object -FilePath $Log
    $exit=$LASTEXITCODE
}finally{$ErrorActionPreference=$previous}
if($exit -ne 0){throw "Backend identity tests failed: $Log"}
$receipt=Get-Content -LiteralPath $Log -Raw
if($receipt -notmatch 'Ran 55 tests' -or $receipt -notmatch '(?m)^OK\s*$'){throw 'Unexpected test count or receipt'}
Write-Host 'B1DE_BACKEND_TESTS=55/55_PASS'
Write-Host 'ANDROID_BASELINE=143/143_PRIOR'
Write-Host 'VISUAL_REVIEW=PENDING'
Write-Host "BACKEND_LOG=$Log"
