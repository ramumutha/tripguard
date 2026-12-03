$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
. .\scripts\Enter-TripGuardEnvironment.ps1
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('Startup-Candidate-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
Write-Host "SOURCE=$((git rev-parse HEAD).Trim())"
Push-Location android
try{
    & $TGGradle $TGJvmArgument :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain --max-workers=1 2>&1 | Tee-Object -FilePath (Join-Path $dir 'build.log') | Out-Host
    if($LASTEXITCODE -ne 0){throw 'BUILD_FAILED'}
    Write-Host 'STARTUP_CANDIDATE_BUILD=PASS'
}finally{Pop-Location;Write-Host "EVIDENCE=$dir";Write-Host 'INSTALL=NO; TEST_EXECUTION=NO; DATA_WIPE=NO'}
