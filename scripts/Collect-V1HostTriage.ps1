# Read-only host and guest triage; preserve all existing data.
param([string]$PriorEvidence='D:\Projects\tripguard-api-evidence\DB-Crash-20261203-151758')
$ErrorActionPreference='Stop'
$adb='D:\Development\SDKs\Android\platform-tools\adb.exe'
$emu='D:\Development\SDKs\Android\emulator\emulator.exe'
$dir=Join-Path 'D:\Projects\tripguard-api-evidence' ('DB-Host-Triage-'+(Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $dir -Force | Out-Null
function Capture([string]$name,[string]$exe,[string]$arguments){
    $out=Join-Path $dir "$name.log"
    $err=Join-Path $dir "$name.stderr.log"
    $p=Start-Process -FilePath $exe -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
    $null=$p.Handle
    if(!$p.WaitForExit(45000)){
        $p.Kill();$p.WaitForExit()
        Write-Host "$name=TIMEOUT"
    }else{
        $p.Refresh()
        Write-Host "$name=EXIT_$($p.ExitCode)"
    }
}
Write-Host '=== HOST ==='
$os=Get-CimInstance Win32_OperatingSystem
$cpu=Get-CimInstance Win32_Processor
[pscustomobject]@{TotalRAM_GB=[math]::Round($os.TotalVisibleMemorySize/1MB,2);FreeRAM_GB=[math]::Round($os.FreePhysicalMemory/1MB,2);CPU_Load=($cpu.LoadPercentage -join ',');LogicalCPU=($cpu.NumberOfLogicalProcessors -join ',')} | Format-List | Out-String | Tee-Object -FilePath (Join-Path $dir 'host.log') | Out-Host
Get-PSDrive C,D | Select-Object Name,@{n='FreeGB';e={[math]::Round($_.Free/1GB,2)}} | Format-Table | Out-String | Tee-Object -FilePath (Join-Path $dir 'disk.log') | Out-Host
Get-Process | Sort-Object WorkingSet64 -Descending | Select-Object -First 12 ProcessName,Id,@{n='RAM_MB';e={[math]::Round($_.WorkingSet64/1MB)}} | Format-Table | Out-String | Tee-Object -FilePath (Join-Path $dir 'process.log') | Out-Host
$avdRoot=if($env:ANDROID_AVD_HOME){$env:ANDROID_AVD_HOME}else{Join-Path $HOME '.android\avd'}
$ini=Join-Path $avdRoot 'Medium_Phone_API_37.0.ini'
if(Test-Path $ini){
    $pathLine=Get-Content $ini | Where-Object {$_ -match '^path='} | Select-Object -First 1
    if($pathLine){
        $config=Join-Path $pathLine.Substring(5) 'config.ini'
        if(Test-Path $config){Get-Content $config | Where-Object {$_ -match '^(hw\.ramSize|hw\.cpu\.ncore|hw\.gpu\.|vm\.heapSize|image\.sysdir|disk\.dataPartition\.size)'} | Tee-Object -FilePath (Join-Path $dir 'avd-config.log') | Out-Host}
    }
}
Capture 'acceleration' $emu '-accel-check'
Get-Content (Join-Path $dir 'acceleration.log')
Capture 'devices' $adb 'devices -l'
Get-Content (Join-Path $dir 'devices.log')
if((Get-Content (Join-Path $dir 'devices.log') -Raw) -match 'emulator-5554\s+device\b'){
    Capture 'guest-cpu' $adb '-s emulator-5554 shell dumpsys cpuinfo'
    Capture 'guest-memory' $adb '-s emulator-5554 shell cat /proc/meminfo'
    Capture 'anr-history' $adb '-s emulator-5554 shell dumpsys activity lastanr'
    Capture 'anr-dropbox' $adb '-s emulator-5554 shell dumpsys dropbox --print data_app_anr'
    Write-Host '=== GUEST CPU ==='
    Get-Content (Join-Path $dir 'guest-cpu.log') -TotalCount 18
    Write-Host '=== GUEST MEMORY ==='
    Get-Content (Join-Path $dir 'guest-memory.log') -TotalCount 6
    Write-Host '=== ANR TARGETED LINES (review privacy) ==='
    Get-ChildItem $dir -Filter 'anr*.log' | Select-String -Pattern 'com.spenmer.tripguard|BIND_APPLICATION|failed to complete startup|^"main"|android.app.ActivityThread|android.app.Instrumentation|net.zetetic|LocalDatabase' -Context 0,3 | Select-Object -Last 25 | Out-Host
}
if(Test-Path $PriorEvidence){
    foreach($name in @('memory','storage','abi','page-size')){
        $f=Join-Path $PriorEvidence "$name.log"
        if(Test-Path $f){Write-Host "=== PRIOR $name ===";Get-Content $f -TotalCount 12}
    }
}
Write-Host "EVIDENCE=$dir"
Write-Host 'REBUILD=NO; RESTART=NO; DATA_WIPE=NO; TEST_EXECUTION=NO'
