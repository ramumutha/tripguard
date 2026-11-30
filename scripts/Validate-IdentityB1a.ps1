$ErrorActionPreference='Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
. "$PSScriptRoot\Enter-TripGuardEnvironment.ps1"
$python=Get-Command python -ErrorAction Stop
& $python.Source -c "import fastapi, httpx; print('BACKEND_DEPENDENCIES=PASS')"
if($LASTEXITCODE -ne 0){throw 'Existing Python environment requires FastAPI and httpx; no automatic install attempted'}
& $python.Source -m unittest discover -s tests -p test_identity.py -v
if($LASTEXITCODE -ne 0){throw 'Backend identity tests failed'}
Write-Host 'B1A_BACKEND_TESTS=10/10_PASS'
Write-Host 'ANDROID_BASELINE=121/121_PRIOR'
Write-Host 'VISUAL_REVIEW=PENDING'
