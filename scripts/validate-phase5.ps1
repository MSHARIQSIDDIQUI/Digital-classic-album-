param(
    [switch]$Build,
    [switch]$RebuildTests,
    [string]$Serial,
    [ValidateRange(1, 30)][int]$TimeoutMinutes = 15
)
$ErrorActionPreference = 'Stop'
if ($Build -and $RebuildTests) { throw 'Choose Build or RebuildTests, not both.' }
$projectRoot = Split-Path $PSScriptRoot -Parent

function Invoke-Phase5Process {
    param([string]$FilePath, [string[]]$Arguments, [int]$TimeoutSeconds = 30,
        [string]$Label = 'Command', [string]$LogPath)
    # Inputs below are fixed switches, class names and APK paths; quotes/newlines are never accepted.
    if (@($Arguments | Where-Object { $_ -match '["\r\n]' }).Count) { throw 'Invalid command argument.' }
    $start = New-Object System.Diagnostics.ProcessStartInfo
    $start.FileName = $FilePath
    $start.Arguments = ($Arguments | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $start.UseShellExecute = $false; $start.CreateNoWindow = $true
    $start.RedirectStandardOutput = $true; $start.RedirectStandardError = $true
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $start
    $writer = $null; $started = $false
    $lines = New-Object 'System.Collections.Generic.List[string]'
    try {
        if ($LogPath) { $writer = New-Object System.IO.StreamWriter($LogPath, $false, (New-Object System.Text.UTF8Encoding($false))); $writer.AutoFlush = $true }
        if (!$process.Start()) { throw "$Label did not start." }; $started = $true
        $clock = [System.Diagnostics.Stopwatch]::StartNew()
        $errors = $process.StandardError.ReadToEndAsync()
        $read = $process.StandardOutput.ReadLineAsync(); $open = $true; $nextHeartbeat = 15
        while ($open -or !$process.HasExited) {
            if ($clock.Elapsed.TotalSeconds -ge $TimeoutSeconds) {
                if (!$process.HasExited) { $process.Kill() }
                throw "$Label exceeded $TimeoutSeconds seconds. See the log; retry only after checking the connected device."
            }
            if ($open -and $read.IsCompleted) {
                $line = $read.GetAwaiter().GetResult()
                if ($null -eq $line) { $open = $false }
                else { $lines.Add($line); if ($writer) { $writer.WriteLine($line) }; Write-Host $line; $read = $process.StandardOutput.ReadLineAsync() }
                continue
            }
            if ($clock.Elapsed.TotalSeconds -ge $nextHeartbeat) {
                Write-Host ("{0} still running ({1}s); waiting for the device/test result..." -f $Label, [int]$clock.Elapsed.TotalSeconds)
                $nextHeartbeat += 15
            }
            [System.Threading.Thread]::Sleep(100)
        }
        if (!$errors.Wait(2000)) { throw "$Label error output did not close." }
        $errorText = $errors.GetAwaiter().GetResult()
        if ($errorText) { $lines.Add($errorText); if ($writer) { $writer.WriteLine($errorText) }; Write-Host $errorText }
        return [pscustomobject]@{ ExitCode = $process.ExitCode; Text = ($lines -join "`n") }
    } finally {
        if ($writer) { $writer.Dispose() }
        if ($started -and !$process.HasExited) { try { $process.Kill() } catch { } }
        $process.Dispose()
    }
}

Push-Location $projectRoot
try {
    if ($Build) { & (Join-Path $PSScriptRoot 'validate-android.ps1') -UseVerifiedGradle }
    elseif ($RebuildTests) { & (Join-Path $PSScriptRoot 'validate-android.ps1') -UseVerifiedGradle -TestApkOnly }
    $adb = Join-Path $projectRoot '.tools/android-sdk/platform-tools/adb.exe'
    if (!(Test-Path -LiteralPath $adb)) { throw 'Portable adb was not found.' }
    $appApk = Join-Path $projectRoot 'app/build/outputs/apk/debug/app-debug.apk'
    $testApk = Join-Path $projectRoot 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
    foreach ($apk in @($appApk, $testApk)) { if (!(Test-Path -LiteralPath $apk)) { throw 'Build both APKs first with -Build.' } }
    $devices = Invoke-Phase5Process -FilePath $adb -Arguments @('devices') -Label 'Device detection'
    if ($devices.ExitCode -ne 0) { throw 'adb device detection failed.' }
    $ready = @($devices.Text -split "`n" | Where-Object { $_ -match '^\S+\s+device\s*$' } | ForEach-Object { ($_ -split '\s+')[0] })
    if ($Serial) {
        if ($Serial -notmatch '^[a-zA-Z0-9._:-]+$' -or $Serial -notin $ready) { throw 'Requested device is not connected/authorized. Unlock it and check USB debugging.' }
    } else {
        if ($ready.Count -ne 1) { throw 'Connect exactly one authorized phone/emulator, or pass -Serial for one listed device.' }
        $Serial = $ready[0]
    }
    foreach ($apk in @($appApk, $testApk)) {
        $installed = Invoke-Phase5Process -FilePath $adb -Arguments @('-s', $Serial, 'install', '-r', $apk) -TimeoutSeconds 120 -Label 'APK update'
        if ($installed.ExitCode -ne 0 -or $installed.Text -notmatch '(?m)^Success\s*$') { throw 'APK update failed. Accept any phone installation prompt; do not uninstall or clear app data.' }
    }
    $classes = @('VideoTrimTest', 'VideoAudioExportTest', 'VideoStudioEngineTest', 'VideoExportTest',
        'AlbumMovieExportTest', 'ClassicCinemaTest', 'StoryTemplateRenderTest') | ForEach-Object { 'com.classicmoments.studio.' + $_ }
    $logs = Join-Path $projectRoot '.tools'
    $deviceLog = Join-Path $logs 'phase5-device-tests.log'
    $expected = 18
    Write-Host "Running $expected focused native output tests on $Serial. These inspect media without tapping through app screens."
    try {
        $result = Invoke-Phase5Process -FilePath $adb -Arguments @('-s', $Serial, 'shell', 'am', 'instrument', '-w', '-r',
            '-e', 'class', ($classes -join ','), 'com.classicmoments.studio.test/androidx.test.runner.AndroidJUnitRunner') `
            -TimeoutSeconds ($TimeoutMinutes * 60) -Label 'Phase 5 tests' -LogPath $deviceLog
    } catch {
        $reason = $_.Exception.Message
        Add-Content -LiteralPath $deviceLog -Value ("`nRUNNER ERROR: " + $reason)
        # Stop only the test target on this selected device; never reset the global adb server or clear data.
        try { $null = Invoke-Phase5Process -FilePath $adb -Arguments @('-s', $Serial, 'shell', 'am', 'force-stop', 'com.classicmoments.studio') -TimeoutSeconds 20 -Label 'Stop interrupted tests' } catch { Write-Warning 'Could not stop interrupted tests; close the app on the phone.' }
        throw $reason
    }
    if ($result.ExitCode -ne 0 -or $result.Text -notmatch "OK \($expected tests\)" -or $result.Text -match 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED') {
        throw "Phase 5 did not pass all $expected tests. Share .tools/phase5-device-tests.log; no full-suite rerun is needed."
    }
    Write-Host "PASS: $expected focused native tests. Finish the short checklist in docs/PHASE5_VERIFICATION.md."
    $opened = Invoke-Phase5Process -FilePath $adb -Arguments @('-s', $Serial, 'shell', 'am', 'start', '-W', '-n', 'com.classicmoments.studio/.MainActivity') -TimeoutSeconds 30 -Label 'Open app'
    if ($opened.ExitCode -ne 0) { Write-Warning 'Tests passed, but app launch failed. Open Classic Moments Studio manually.' }
} finally { Pop-Location }
