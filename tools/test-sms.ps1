param(
    [ValidateSet('warning', 'penalty', 'other-sender')]
    [string]$Scenario = 'warning',
    [string]$Serial,
    [long]$SmsTime = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
)

# ASCII source and ASCII shell arguments avoid Windows terminal encoding issues.
$ErrorActionPreference = 'Stop'
$adbCommand = Get-Command adb -ErrorAction SilentlyContinue
$adbPath = if ($adbCommand) { $adbCommand.Source } else { $null }
$sdkCandidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk'),
    (Join-Path $env:USERPROFILE '.cache\blman-android-tools\android-sdk'))
if (-not $adbPath) {
    foreach ($sdkPath in $sdkCandidates) {
        if (-not $sdkPath) { continue }
        $candidate = Join-Path $sdkPath 'platform-tools\adb.exe'
        if (Test-Path -LiteralPath $candidate) { $adbPath = $candidate; break }
    }
}
if (-not $adbPath) { throw 'ADB not found. Set ANDROID_HOME to your Android SDK directory.' }

$deviceOutput = & $adbPath devices -l
if ($LASTEXITCODE -ne 0) { throw 'ADB could not list devices.' }
$connected = @($deviceOutput | ForEach-Object {
    if ($_ -match '^(\S+)\s+device(?:\s|$)') { $Matches[1] }
})
if (-not $connected.Count) {
    $deviceOutput | Write-Host
    throw 'No authorized device. Connect a USB data cable, enable USB debugging, unlock the phone and accept its authorization prompt.'
}
if ($Serial) {
    if ($connected -notcontains $Serial) { throw "Device not connected or authorized: $Serial" }
} elseif ($connected.Count -eq 1) { $Serial = $connected[0] }
else { throw 'Multiple devices detected. Run again with -Serial DEVICE_ID.' }

$sender = if ($Scenario -eq 'other-sender') { '13800138000' } else { '121234403' }
if ($Scenario -eq 'penalty') {
    # Traffic penalty only, no request to move.
    $body = [regex]::Unescape('\u60a8\u7684\u8f66\u8f86\u8fdd\u6cd5\u505c\u8f66\uff0c\u8bf7\u4e8e30\u65e5\u5185\u63a5\u53d7\u5904\u7406\u3002')
} else {
    # Parking warning with an immediate request to leave.
    $body = [regex]::Unescape('\u672a\u6309\u89c4\u5b9a\u505c\u653e\uff0c\u8bf7\u7acb\u5373\u9a76\u79bb\uff0c\u8c22\u8c22\u914d\u5408\uff01')
}
$octal = ([Text.Encoding]::UTF8.GetBytes($body) | ForEach-Object {
    '\' + [Convert]::ToString($_, 8).PadLeft(3, '0')
}) -join ''

Write-Host "Device: $Serial; scenario: $Scenario; SMS time: $SmsTime"
Write-Host 'Requires the debug APK. Enable monitoring in the app first.'
Write-Host 'A matching warning will play at maximum alarm volume until you stop it.'
$launchOutput = & $adbPath -s $Serial shell am start -W -n 'com.jhq.smsmonitor/.ParkingActivity'
$launchOutput | Write-Host
if ($LASTEXITCODE -ne 0 -or ($launchOutput -join "`n") -match '(?im)^Error') {
    throw 'Could not open the app. Install the debug APK first.'
}

# Only octal digits reach the remote shell. printf reconstructs UTF-8 on Android.
$remoteCommand = 'am broadcast -n com.jhq.smsmonitor/.DebugSmsReceiver --es sender {0} --es body "$(printf ''{1}'')" --el sms_time {2}' -f $sender, $octal, $SmsTime
& $adbPath -s $Serial shell $remoteCommand
if ($LASTEXITCODE -ne 0) { throw 'Replay failed. Check USB authorization and the installed debug APK.' }
Write-Host 'This replays app matching/startup only; it does not emulate modem SMS delivery.'
