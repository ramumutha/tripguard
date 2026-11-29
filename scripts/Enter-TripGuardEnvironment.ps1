# Dot-source before any TripGuard Gradle invocation.
$TGRepo = Split-Path -Parent $PSScriptRoot
$TGJava = $env:JAVA25_HOME
if (-not $TGJava -or -not (Test-Path "$TGJava\bin\java.exe")) { $TGJava = 'D:\Development\SDKs\Java\jdk-25.0.4' }
$TGGradle = 'D:\DevTools\Gradle\gradle-9.7.0\bin\gradle.bat'
$env:ANDROID_HOME = 'D:\Development\SDKs\Android'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$TGAdb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$env:ANDROID_SERIAL = 'emulator-5554'
foreach ($TGPath in @("$TGJava\bin\java.exe", $TGGradle, $TGAdb)) {
    if (-not (Test-Path -LiteralPath $TGPath)) { throw "Missing required tool: $TGPath" }
}
$env:JAVA_HOME = $TGJava
$env:PATH = "$TGJava\bin;$env:PATH"
$TGJvmArgument = "-Dorg.gradle.java.home=$TGJava"
$TGJavaVersion = & "$TGJava\bin\java.exe" --version
if ($LASTEXITCODE -ne 0 -or ($TGJavaVersion -join ' ') -notmatch '(java|openjdk)\s+25\.') { throw 'JDK 25 required' }
$TGJavaVersion
Push-Location (Join-Path $TGRepo 'android')
try {
    $TGVersion = & $TGGradle $TGJvmArgument --version
    if ($LASTEXITCODE -ne 0) { throw 'Gradle version failed' }
    $TGVersion
    $TGText = $TGVersion -join ' '
    if ($TGText -notmatch 'Gradle 9\.7\.0\s') { throw 'Gradle 9.7.0 required' }
    if ($TGText -notmatch 'Launcher JVM:\s+25\.') { throw 'Launcher JDK 25 required' }
    $TGDaemon = $TGVersion | Where-Object { $_ -match '^Daemon JVM:' }
    if (("$TGDaemon" -notmatch 'Compatible with Java 25,') -and ("$TGDaemon" -notlike "*$TGJava*")) { throw 'Daemon JDK 25 criteria required' }
    $TGProbeScript = Join-Path ([System.IO.Path]::GetTempPath()) ('tripguard-' + [guid]::NewGuid().ToString() + '.gradle')
    try {
        $TGProbeLines = @(
            'gradle.settingsEvaluated {',
            '    def feature = Runtime.version().feature()',
            '    println("TRIPGUARD_DAEMON_JAVA_FEATURE=" + feature)',
            '    println("TRIPGUARD_DAEMON_JAVA_HOME=" + System.getProperty("java.home"))',
            '    if (feature != 25) throw new GradleException("TripGuard requires Java 25")',
            '}'
        )
        Set-Content -LiteralPath $TGProbeScript -Value $TGProbeLines -Encoding ASCII
        $TGProbeOutput = & $TGGradle $TGJvmArgument --init-script $TGProbeScript --no-configuration-cache --console=plain help
        $TGProbeExit = $LASTEXITCODE
        $TGProbeOutput | Write-Host
        if ($TGProbeExit -ne 0 -or -not ($TGProbeOutput -contains 'TRIPGUARD_DAEMON_JAVA_FEATURE=25')) { throw 'Actual daemon JDK 25 verification failed' }
    } finally {
        if (Test-Path -LiteralPath $TGProbeScript) { Remove-Item -LiteralPath $TGProbeScript }
    }
} finally { Pop-Location }
Write-Host "EFFECTIVE_JAVA_HOME=$env:JAVA_HOME"
Write-Host 'TRIPGUARD_ENVIRONMENT=PASS'
