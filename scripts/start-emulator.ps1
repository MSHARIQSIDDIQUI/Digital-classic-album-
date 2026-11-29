param([int]$TimeoutSeconds = 180)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$env:ANDROID_HOME = Join-Path $projectRoot '.tools/android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:ANDROID_USER_HOME = Join-Path $projectRoot '.tools/android-user'
$env:ANDROID_AVD_HOME = Join-Path $projectRoot '.tools/avd'
$adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
$emulator = Join-Path $env:ANDROID_HOME 'emulator/emulator.exe'
if (!(Test-Path $adb) -or !(Test-Path $emulator)) { throw 'Project-local Android SDK/emulator not found.' }
if ($TimeoutSeconds -lt 30) { throw 'Use a timeout of at least 30 seconds.' }
$logs = Join-Path $projectRoot '.tools'
if (!(Get-Process emulator,qemu-system-x86_64 -ErrorAction SilentlyContinue)) {
    # Bypass Quick Boot snapshots without erasing userdata, installed apps or media.
    Start-Process -FilePath $emulator -ArgumentList '-avd','ClassicMomentsApi26','-no-snapshot',
        '-gpu','swiftshader_indirect','-no-audio','-camera-back','emulated','-camera-front','none' `
        -RedirectStandardOutput (Join-Path $logs 'emulator-startup.log') `
        -RedirectStandardError (Join-Path $logs 'emulator-startup-error.log') | Out-Null
}
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
Write-Host 'Waiting for Android to finish booting. The emulator window will stay open.'
while ((Get-Date) -lt $deadline) {
    $devices = @(& $adb devices | Where-Object { $_ -match '^emulator-\d+\s+device$' })
    if ($devices.Count -gt 1) { throw 'Multiple emulators are connected; close the extra one and retry.' }
    if ($devices.Count -eq 1) {
        $serial = ($devices[0] -split '\s+')[0]
        $boot = & $adb -s $serial shell getprop sys.boot_completed 2>$null
        if ($LASTEXITCODE -eq 0 -and "$boot".Trim() -eq '1') {
            Write-Host "Android ready: $serial"
            exit 0
        }
    }
    Start-Sleep -Seconds 3
}
throw 'Android did not become ready within the timeout. Share .tools/emulator-startup.log and emulator-startup-error.log; do not wipe the device.'
