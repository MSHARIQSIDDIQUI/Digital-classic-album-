param(
    [switch]$Build,
    [switch]$ReportOnly,
    [Parameter(Mandatory = $true)][ValidatePattern('^[A-Za-z0-9._:-]+$')][string]$Serial
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$adbPath = Join-Path $projectRoot '.tools/android-sdk/platform-tools/adb.exe'
$testApk = Join-Path $projectRoot 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
$logDirectory = Join-Path $projectRoot '.tools'
New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null
$logPath = Join-Path $logDirectory 'sphere-readiness-device.log'
if ($Build -and $ReportOnly) { throw 'ReportOnly does not need Build.' }
if (!$ReportOnly -or !(Test-Path -LiteralPath $logPath)) {
    Set-Content -LiteralPath $logPath -Value 'Sphere readiness probe: one test; no camera open/capture or data clearing.' -Encoding UTF8
}
function Invoke-ProbeAdb {
    param([string[]]$AdbArguments, [int]$TimeoutSeconds = 60, [switch]$Quiet)
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $adbPath
    $startInfo.Arguments = ($AdbArguments | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }) -join ' '
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $startInfo
    try {
        if (!$process.Start()) { throw 'Could not start the project ADB.' }
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        if (!$process.WaitForExit($TimeoutSeconds * 1000)) {
            try { $process.Kill() } catch {}
            throw "ADB probe timed out after $TimeoutSeconds seconds. No server reset or app-data clearing was performed."
        }
        $output = $stdoutTask.GetAwaiter().GetResult() + $stderrTask.GetAwaiter().GetResult()
        Add-Content -LiteralPath $logPath -Value $output -Encoding UTF8
        if (!$Quiet) { Write-Host $output }
        if ($process.ExitCode -ne 0) { throw "ADB probe command failed. See $logPath" }
        return $output
    } finally { $process.Dispose() }
}
Push-Location $projectRoot
try {
    if ($Build) { & (Join-Path $PSScriptRoot 'validate-android.ps1') -UseVerifiedGradle -TestApkOnly }
    if (!(Test-Path -LiteralPath $adbPath) -or (!$ReportOnly -and !(Test-Path -LiteralPath $testApk))) {
        throw 'Project ADB/test APK is missing. Retry with -Build after SDK setup.'
    }
    $deviceState = Invoke-ProbeAdb -AdbArguments @('-s', $Serial, 'get-state')
    if ($deviceState -notmatch '(?m)^device\r?$') { throw 'Unlock and authorize the named phone, then retry.' }
    if (!$ReportOnly) {
        $null = Invoke-ProbeAdb -AdbArguments @('-s', $Serial, 'install', '-r', $testApk) -TimeoutSeconds 90
        $result = Invoke-ProbeAdb -AdbArguments @('-s', $Serial, 'shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
            'com.classicmoments.studio.SphereCaptureReadinessTest', 'com.classicmoments.studio.test/androidx.test.runner.AndroidJUnitRunner')
        if ($result -notmatch 'OK \(1 test\)' -or $result -notmatch 'INSTRUMENTATION_CODE: -1' -or $result -match 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=') {
            throw "Readiness test did not finish successfully. Share $logPath"
        }
    }
    # AndroidJUnitRunner need not forward println output. Read the dedicated report written by the passing test.
    $reportText = Invoke-ProbeAdb -AdbArguments @('-s', $Serial, 'exec-out', 'run-as', 'com.classicmoments.studio',
        'cat', 'cache/sphere-capture-readiness.json') -Quiet
    $report = $reportText | ConvertFrom-Json
    if ($report.readOnlyProbe -ne $true -or $report.cameraOpened -ne $false -or $report.captureEnabled -ne $false -or $report.calibrationVerified -ne $false -or !$report.api) {
        throw 'Unexpected readiness report. No capture has been enabled.'
    }
    $reportPath = Join-Path $logDirectory 'sphere-readiness-report.json'
    $reportText | Set-Content -LiteralPath $reportPath -Encoding UTF8
    $summary = 'SPHERE_READINESS ' + ($report | ConvertTo-Json -Depth 10 -Compress)
    Add-Content -LiteralPath $logPath -Value $summary -Encoding UTF8
    Write-Host $summary
    Write-Host 'Readiness report collected. This does not enable 360 capture or certify safe mobile stitching.'
    Write-Host "Report: $reportPath"
} finally { Pop-Location }
