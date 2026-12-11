# Sends one debug command to the debug or staging app and prints its OFSTATE line.
#   scripts\device.ps1 -Cmd dump [-Extra @('--es','key','value')] [-Device emu] [-WaitMs 300]
param(
    [Parameter(Mandatory)][string]$Cmd,
    [string[]]$Extra = @(),
    [string]$Device = 'emu',
    [int]$WaitMs = 0
)
. "$PSScriptRoot\env.ps1"
$serial = Resolve-OfSerial $Device
# adb shell joins its arguments with spaces for sh: quote every value that has one
$quoted = $Extra | ForEach-Object { if ($_ -match '\s') { "'" + ($_ -replace "'", "'\''") + "'" } else { $_ } }
# -f 32: FLAG_INCLUDE_STOPPED_PACKAGES, so a command also reaches the app after it was force-stopped
$receiver = "$OF_APP_ID/dev.oneform.launcher.DebugReceiver"
$args2 = @('shell', 'am', 'broadcast', '-f', '32', '-n', $receiver, '-a', 'of.CMD', '--es', 'cmd', $Cmd) + $quoted
$out = & $OF_ADB -s $serial @args2
if ($WaitMs -gt 0) {
    Start-Sleep -Milliseconds $WaitMs
    $out = & $OF_ADB -s $serial shell am broadcast -f 32 -n $receiver -a of.CMD --es cmd dump
}
$data = "$out" -replace '(?s)^.*data="(.*)".*$', '$1'
if ($data -ne "$out" -and $data.StartsWith('{')) {
    "OFSTATE : $data"
} else {
    $p = Get-OfPid $serial
    if ($p) { & $OF_ADB -s $serial logcat -d --pid=$p -s OFSTATE:I | Select-Object -Last 1 } else { "no result: $out" }
}
