$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)
. .\scripts\Enter-TripGuardEnvironment.ps1
$device="emulator-5554"
$evidence="D:\Projects\tripguard-api-evidence"
$stamp=Get-Date -Format "yyyyMMdd-HHmmss"
$source=(git rev-parse HEAD).Trim()
Write-Host "SOURCE=$source"
if ((& $TGAdb -s $device shell getprop sys.boot_completed | Out-String).Trim() -ne "1"){throw "ANDROID_NOT_READY"}
Push-Location android
try{
    & $TGGradle $TGJvmArgument :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain --max-workers=2
    if($LASTEXITCODE -ne 0){throw "BUILD_FAILED"}
}finally{Pop-Location}
foreach($apk in @("android\app\build\outputs\apk\debug\app-debug.apk","android\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk")){
    & $TGAdb -s $device install -r $apk
    if($LASTEXITCODE -ne 0){throw "INSTALL_FAILED"}
}
& $TGAdb -s $device shell am force-stop com.spenmer.tripguard
& $TGAdb -s $device shell am force-stop com.spenmer.tripguard.test
$log=Join-Path $evidence "DB-Migration-Focused-$stamp.log"
$result=& $TGAdb -s $device shell am instrument -w -r -e class com.spenmer.tripguard.LocalDatabaseMigrationTest com.spenmer.tripguard.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | Tee-Object -FilePath $log | Out-String
Write-Host $result
if($LASTEXITCODE -ne 0 -or $result -notmatch 'OK \(3 tests\)' -or $result -match 'FAILURES!!!|INSTRUMENTATION_FAILED'){throw "MIGRATION_NOT_QUALIFIED; $log"}
Write-Host "MIGRATION_FIXTURES=3/3_PASS"
Write-Host "PRODUCTION_CUTOVER=NOT_ENABLED"
Write-Host "DATA_WIPE=NO"
Write-Host "EVIDENCE=$log"
