# Dot-source in the current PowerShell session before any TripGuard Gradle build.
$TGRepo = Split-Path -Parent $PSScriptRoot
$TGJava = $env:JAVA25_HOME
if (-not $TGJava -or -not (Test-Path "$TGJava\bin\java.exe")) { $TGJava = 'D:\Development\SDKs\Java\jdk-25.0.4' }
$TGGradle = 'D:\DevTools\Gradle\gradle-9.7.0\bin\gradle.bat'
$env:ANDROID_HOME = 'D:\Development\SDKs\Android'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$TGAdb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$env:ANDROID_SERIAL = 'emulator-5554'
foreach ($TGPath in @("$TGJava\bin\java.exe",$TGGradle,$TGAdb)) { if (!(Test-Path $TGPath)) { throw "Missing required tool: $TGPath" } }
$env:JAVA_HOME = $TGJava
$env:PATH = "$TGJava\bin;$env:PATH"
$TGJvmArgument = "-Dorg.gradle.java.home=$TGJava"
$TGJavaVersion = & "$TGJava\bin\java.exe" --version
if ($LASTEXITCODE -ne 0 -or ($TGJavaVersion -join "`n") -notmatch '(java|openjdk)\s+25\.') { throw 'JDK 25 required' }
$TGJavaVersion
Push-Location (Join-Path $TGRepo 'android')
try {
    $TGVersion = & $TGGradle $TGJvmArgument --version
    if ($LASTEXITCODE -ne 0) { throw 'Gradle version failed' }
    $TGVersion
    $TGDaemon = $TGVersion | Where-Object { $_ -match '^Daemon JVM:' }
    $TGDaemonCriteria = "$TGDaemon" -match '^Daemon JVM:\s+Compatible with Java 25(?:,|\s|$)'
    $TGDaemonPath = "$TGDaemon" -like "*$TGJava*"
    if (($TGVersion -join "`n") -notmatch '(?m)^Gradle 9\.7\.0\s*
} finally { Pop-Location }
Write-Host "EFFECTIVE_JAVA_HOME=$env:JAVA_HOME"
Write-Host 'TRIPGUARD_ENVIRONMENT=PASS'
 -or ($TGVersion -join "`n") -notmatch 'Launcher JVM:\s+25(?:\.|\s|$)' -or -not ($TGDaemonCriteria -or $TGDaemonPath)) { throw 'Unexpected Gradle or JVM configuration' }
    # Verify the JVM inside a real Gradle invocation, not only --version criteria.
    $TGProbe = [System.IO.Path]::GetTempFileName()
    try {
        @'
gradle.settingsEvaluated {
    def feature = Runtime.version().feature()
    println("TRIPGUARD_DAEMON_JAVA_FEATURE=" + feature)
    println("TRIPGUARD_DAEMON_JAVA_HOME=" + System.getProperty("java.home"))
    if (feature != 25) throw new GradleException("TripGuard requires Gradle daemon Java 25")
}
'@ | Set-Content -LiteralPath $TGProbe -Encoding ASCII
        $TGProbeScript = "$TGProbe.gradle"
        Move-Item -LiteralPath $TGProbe -Destination $TGProbeScript
        $TGProbeOutput = & $TGGradle $TGJvmArgument --init-script $TGProbeScript --no-configuration-cache --console=plain help
        $TGProbeExit = $LASTEXITCODE
        $TGProbeOutput | Write-Host
        if ($TGProbeExit -ne 0 -or ($TGProbeOutput -join "`n") -notmatch '(?m)^TRIPGUARD_DAEMON_JAVA_FEATURE=25\s*
} finally { Pop-Location }
Write-Host "EFFECTIVE_JAVA_HOME=$env:JAVA_HOME"
Write-Host 'TRIPGUARD_ENVIRONMENT=PASS'
) { throw 'Gradle daemon Java 25 execution verification failed' }
    } finally {
        if (Test-Path -LiteralPath $TGProbe) { Remove-Item -LiteralPath $TGProbe }
        if ($TGProbeScript -and (Test-Path -LiteralPath $TGProbeScript)) { Remove-Item -LiteralPath $TGProbeScript }
    }
} finally { Pop-Location }
Write-Host "EFFECTIVE_JAVA_HOME=$env:JAVA_HOME"
Write-Host 'TRIPGUARD_ENVIRONMENT=PASS'
