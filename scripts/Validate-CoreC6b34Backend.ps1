param([switch]$InstallDependencies)
$ErrorActionPreference='Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
if((git branch --show-current).Trim() -ne 'feat/core-completion'){throw 'Unexpected branch'}
Write-Host ('SOURCE='+(git rev-parse HEAD).Trim())
. "$PSScriptRoot\Enter-TripGuardBackendEnvironment.ps1" -InstallDependencies:$InstallDependencies
$Evidence='D:\Projects\tripguard-api-evidence'
New-Item -ItemType Directory -Force $Evidence | Out-Null
$Stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$Log=Join-Path $Evidence "C6b34-Backend-$Stamp.log"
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
if($receipt -notmatch 'Ran 104 tests' -or $receipt -notmatch '(?m)^OK\s*$'){throw 'Unexpected test count or receipt'}
Write-Host 'C6B34_BACKEND_TESTS=104/104_PASS'
Write-Host 'ANDROID_BASELINE=254/254_PRIOR'
Write-Host 'VISUAL_REVIEW=PENDING'
Write-Host "BACKEND_LOG=$Log"
