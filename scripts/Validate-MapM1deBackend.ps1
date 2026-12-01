param([switch]$InstallDependencies)
$ErrorActionPreference='Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
if((git branch --show-current).Trim() -ne 'feat/society-pilot-polish'){throw 'Unexpected branch'}
Write-Host ('SOURCE='+(git rev-parse HEAD).Trim())
. "$PSScriptRoot\Enter-TripGuardBackendEnvironment.ps1" -InstallDependencies:$InstallDependencies
$Evidence='D:\Projects\tripguard-api-evidence'
New-Item -ItemType Directory -Force $Evidence | Out-Null
$Stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$Log=Join-Path $Evidence "M1de-Backend-$Stamp.log"
$psi=New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName=$TGBackendPython
$psi.Arguments='-m unittest discover -s tests -p test_*.py -v'
$psi.WorkingDirectory=(Get-Location).Path
$psi.UseShellExecute=$false
$psi.RedirectStandardOutput=$true
$psi.RedirectStandardError=$true
$process=[System.Diagnostics.Process]::Start($psi)
try{
    $stdout=$process.StandardOutput.ReadToEndAsync()
    $stderr=$process.StandardError.ReadToEndAsync()
    $process.WaitForExit()
    $exit=$process.ExitCode
    $receipt=$stdout.GetAwaiter().GetResult()+[Environment]::NewLine+$stderr.GetAwaiter().GetResult()
    $receipt | Set-Content -LiteralPath $Log -Encoding UTF8
    Write-Host $receipt
}finally{$process.Dispose()}
if($exit -ne 0){throw "Backend identity tests failed: $Log"}
$receipt=Get-Content -LiteralPath $Log -Raw
if($receipt -notmatch 'Ran 83 tests' -or $receipt -notmatch '(?m)^OK\s*$'){throw 'Unexpected test count or receipt'}
Write-Host 'M1DE_BACKEND_TESTS=83/83_PASS'
Write-Host 'ANDROID_BASELINE=175/175_PRIOR'
Write-Host 'VISUAL_REVIEW=PENDING'
Write-Host "BACKEND_LOG=$Log"
