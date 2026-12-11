# Direct-boot test (phase 01 acceptance 3 and 4; PLAN 5.4). On OneForm's own emulator only.
#   scripts\boot-test.ps1             the installed build must be resumed under the lock screen, then keep its pid
#   scripts\boot-test.ps1 -Expect fallback   control build (-NoDirectBoot): FallbackHome before the unlock
# Sets PIN 1234, reboots, records state before and after the unlock, clears the PIN. Writes captures\boot-test-*.txt.
param(
    [ValidateSet('oneform', 'fallback')][string]$Expect = 'oneform',
    [string]$Pin = '1234',
    [int]$TimeoutSeconds = 240
)
. "$PSScriptRoot\env.ps1"
$s = $OF_EMU_SERIAL
if (-not (Test-OfEmulatorRunning)) { throw "the emulator is not running: scripts\emulator.ps1 -Start" }
New-Item -ItemType Directory -Force $OF_CAPTURES | Out-Null
$report = [System.Collections.Generic.List[string]]::new()
function Note([string]$line) { $report.Add($line); Write-Host $line }
function Sh([string]$cmd) { ("$(& $OF_ADB -s $s shell $cmd 2>&1)" -replace '\s*Failed to write while dumping service.*$', '').Trim() }

function Get-State([string]$label) {
    Note "--- $label"
    Note ("user state: " + (Sh "dumpsys user | grep -m1 -o 'State: [A-Z_]*'"))
    Note ("resumed:    " + (Sh "dumpsys activity activities | grep -m1 -E 'topResumedActivity=|ResumedActivity:'"))
    $pidNow = Sh "pidof $OF_APP_ID"
    Note "pid:        $pidNow"
    return $pidNow
}

Note "boot-test $(Get-Date -Format s) expect=$Expect home=$(Get-OfHomeActivity $s)"
Sh "locksettings set-pin $Pin" | Out-Null
& $OF_ADB -s $s reboot
Start-Sleep -Seconds 5
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
do {
    Start-Sleep -Seconds 3
    $booted = "$(& $OF_ADB -s $s shell getprop sys.boot_completed 2>$null)".Trim() -eq '1'
} until ($booted -or (Get-Date) -gt $deadline)
if (-not $booted) { throw "the emulator did not boot in $TimeoutSeconds s" }
Start-Sleep -Seconds 8   # let home settle under the lock screen

$lockedPid = Get-State 'before unlock'
$crash = & $OF_ADB -s $s logcat -d -b crash 2>$null | Select-String $OF_APP_ID
Note ("crashes:    " + $(if ($crash) { ($crash | Select-Object -First 3) -join ' | ' } else { 'none' }))
$gateFired = & $OF_ADB -s $s logcat -d 2>$null | Select-String 'touched before the first unlock'
Note ("gate guard: " + $(if ($gateFired) { 'FIRED' } else { 'quiet' }))

# Unlock: wake, swipe up to the bouncer, type the PIN.
Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null
Start-Sleep -Seconds 1
Sh 'input swipe 540 1900 540 600 200' | Out-Null
Start-Sleep -Seconds 1
Sh "input text $Pin" | Out-Null
Sh 'input keyevent KEYCODE_ENTER' | Out-Null
Start-Sleep -Seconds 6

$unlockedPid = Get-State 'after unlock'
$dump = & "$PSScriptRoot\device.ps1" -Cmd dump
Note "dump:       $dump"
$log = & "$PSScriptRoot\device.ps1" -Cmd bootlog
Note "bootlog:    $log"

Sh "locksettings clear --old $Pin" | Out-Null

$resumedLocked = $report | Where-Object { $_ -like 'resumed:*' } | Select-Object -First 1
$ok = if ($Expect -eq 'oneform') {
    ($resumedLocked -match [regex]::Escape("$OF_APP_ID/dev.oneform.launcher.home.HomeActivity")) -and
        $lockedPid -and ($lockedPid -eq $unlockedPid) -and -not $crash -and -not $gateFired -and
        ($dump -match '"built":true')
} else {
    ($resumedLocked -match 'FallbackHome') -and ($dump -match '"built":true')
}
Note ("RESULT: " + $(if ($ok) { 'PASS' } else { 'FAIL' }))
$file = Join-Path $OF_CAPTURES "boot-test-$(Get-Date -Format 'yyyyMMdd-HHmmss')-$Expect.txt"
Set-Content -Path $file -Value $report
Write-Host "[boot-test] wrote $file"
