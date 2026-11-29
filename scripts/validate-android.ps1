param([switch]$DeviceTests, [switch]$UseVerifiedGradle, [switch]$DeviceOnly, [switch]$TestApkOnly)
if ($DeviceOnly) { $DeviceTests = $true }
$ErrorActionPreference = 'Stop'
if ($TestApkOnly -and $DeviceOnly) { throw 'Choose TestApkOnly or DeviceOnly, not both.' }
$env:DEBUG = ''
$projectRoot = Split-Path $PSScriptRoot -Parent
$portableJdk = Get-ChildItem (Join-Path $projectRoot '.tools/jdk17') -Directory -ErrorAction SilentlyContinue |
    Where-Object { Test-Path (Join-Path $_.FullName 'bin/java.exe') } |
    Sort-Object Name -Descending | Select-Object -First 1
if ($portableJdk) { $env:JAVA_HOME = $portableJdk.FullName }
if (!$env:JAVA_HOME -or !(Test-Path (Join-Path $env:JAVA_HOME 'bin/java.exe'))) {
    throw 'Set JAVA_HOME to JDK 17, or extract JDK 17 into .tools/jdk17/<jdk-directory>.'
}
$env:GRADLE_USER_HOME = Join-Path $projectRoot '.tools/gradle-home'
$portableSdk = Join-Path $projectRoot '.tools/android-sdk'
if (Test-Path $portableSdk) { $env:ANDROID_HOME = $portableSdk }
$portableAndroidUser = Join-Path $projectRoot '.tools/android-user'
if (Test-Path $portableAndroidUser) { $env:ANDROID_USER_HOME = $portableAndroidUser }
$gradleCommand = Join-Path $projectRoot 'gradlew.bat'
if ($UseVerifiedGradle) {
    $baseline = Get-ChildItem (Join-Path $env:GRADLE_USER_HOME 'wrapper/dists/gradle-8.11.1-bin') -Filter gradle.bat -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if (!$baseline) { throw 'The installed Gradle 8.11.1 baseline was not found.' }
    $gradleCommand = $baseline.FullName
}
$logDirectory = Join-Path $projectRoot '.tools'
New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null
Push-Location $projectRoot
try {
    if (!$DeviceOnly) {
        # Windows PowerShell treats native stderr as ErrorRecord. Capture it fully
        # rather than stopping the pipeline before Gradle's real error is logged.
        $savedErrorPreference = $ErrorActionPreference
        try {
            $ErrorActionPreference = 'Continue'
            [string[]]$buildTasks = if ($TestApkOnly) { @(':app:assembleDebugAndroidTest') }
                else { @(':core:albums:test', ':app:testDebugUnitTest', ':app:assembleDebug', ':app:lintDebug', ':app:assembleDebugAndroidTest') }
            & $gradleCommand @buildTasks --no-daemon --max-workers=1 --console=plain 2>&1 | Tee-Object -FilePath (Join-Path $logDirectory 'validation-build.log')
            $buildExitCode = $LASTEXITCODE
        } finally { $ErrorActionPreference = $savedErrorPreference }
        if ($buildExitCode -ne 0) { throw 'Android build or static validation failed. See .tools/validation-build.log.' }
    }
    if ($DeviceTests) {
        if (!(Test-Path 'app/build/outputs/apk/debug/app-debug.apk') -or
            !(Test-Path 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')) {
            throw 'Build both APKs successfully before running device-only validation.'
        }
        & $gradleCommand --stop
        $adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
        $devices = @(& $adb devices | Where-Object { $_ -match '^\S+\s+device$' })
        if ($devices.Count -ne 1) { throw 'Start exactly one emulator or connect one test phone, then retry.' }
        $serial = ($devices[0] -split '\s+')[0]
        & $adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
        if ($LASTEXITCODE -ne 0) { throw 'App update failed. Do not uninstall or clear data; share the error.' }
        & $adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
        if ($LASTEXITCODE -ne 0) { throw 'Test APK update failed.' }
        $deviceLog = Join-Path $logDirectory 'validation-device-tests.log'
        & $adb -s $serial shell am instrument -w -r com.classicmoments.studio.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | Tee-Object -FilePath $deviceLog
        if ($LASTEXITCODE -ne 0 -or !(Select-String -LiteralPath $deviceLog -Pattern 'OK \(\d+ tests?\)' -Quiet)) {
            throw 'Android device tests failed; share .tools/validation-device-tests.log.'
        }
        & $adb -s $serial shell am start -W -n com.classicmoments.studio/.MainActivity
    }
} finally { Pop-Location }
