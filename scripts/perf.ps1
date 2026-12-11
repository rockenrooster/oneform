# Performance and memory measurements on the emulator (PLAN section 8). Numbers are relative regression baselines,
# not real-device truth: compare only with runs taken with the same emulator and GPU mode.
#   scripts\perf.ps1 -Baseline                      the image's own launcher: cold x10, hot x10, memory, frames
#   scripts\perf.ps1 -Start cold|hot [-Runs 10]     OneForm (or -Package)
#   scripts\perf.ps1 -Mem
#   scripts\perf.ps1 -Frames pages|drawer|drag   (drag: lifts the first icon, carries it across two page turns)
#   scripts\perf.ps1 -All                           Start cold, Start hot, Mem, Frames pages, Frames drawer
# -Package: the launcher package to measure (default: OneForm's debug/staging id). It is made the home app first.
param(
    [switch]$Baseline,
    [ValidateSet('', 'cold', 'hot')][string]$Start = '',
    [switch]$Mem,
    [ValidateSet('', 'pages', 'drawer', 'drag', 'folder', 'popup')][string]$Frames = '',
    [switch]$All,
    [string]$Package = '',
    [int]$Runs = 10,
    [string]$Label = ''
)
. "$PSScriptRoot\env.ps1"
$s = $OF_EMU_SERIAL
if (-not (Test-OfEmulatorRunning)) { throw "the emulator is not running: scripts\emulator.ps1 -Start" }
if ($Baseline) { $Package = 'com.google.android.apps.nexuslauncher' }
if (-not $Package) { $Package = $OF_APP_ID }
if ($Baseline -or $All) { $Start = ''; $Mem = $false; $Frames = '' }

function Invoke-Sh([string]$cmd) { & $OF_ADB -s $s shell $cmd }
function Get-Median([double[]]$v) {
    if (-not $v -or $v.Count -eq 0) { return $null }
    $o = $v | Sort-Object; $n = $o.Count
    if ($n % 2) { return $o[[int][math]::Floor($n / 2)] } else { return ($o[$n / 2 - 1] + $o[$n / 2]) / 2 }
}

# The HOME activity of $Package, and make it the home app so the HOME intent resolves to it.
$homeComponent = (Invoke-Sh "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME" |
    Where-Object { $_ -match "^\s*$([regex]::Escape($Package))/" } | Select-Object -First 1)
if (-not $homeComponent) { throw "$Package has no HOME activity on the emulator" }
$homeComponent = $homeComponent.Trim()
Invoke-Sh "cmd role add-role-holder android.app.role.HOME $Package 0" | Out-Null
Invoke-Sh "cmd package set-home-activity $homeComponent" | Out-Null
$gpu = "$(Invoke-Sh 'getprop ro.hardware.egl')".Trim()
Write-Host "[perf] $homeComponent (egl: $gpu)"

function Measure-Start([string]$mode) {
    $total = @(); $drawn = @()
    for ($i = 0; $i -lt $Runs; ++$i) {
        Invoke-Sh 'am start -W -n com.android.settings/.Settings' | Out-Null   # another app in front
        Start-Sleep -Milliseconds 800
        if ($mode -eq 'cold') { Invoke-Sh "am force-stop $Package" | Out-Null; Start-Sleep -Milliseconds 500 }
        & $OF_ADB -s $s logcat -c -b main 2>$null   # our own emulator: clearing its log is allowed
        $out = Invoke-Sh "am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n $homeComponent"
        $state = ($out | Select-String 'LaunchState: (\w+)').Matches.Groups[1].Value
        $t = ($out | Select-String 'TotalTime: (\d+)').Matches.Groups[1].Value
        if ($t) { $total += [double]$t }
        Start-Sleep -Milliseconds 1500
        $fd = & $OF_ADB -s $s logcat -d -s ActivityTaskManager:I | Select-String 'Fully drawn .*\+(?:(\d+)s)?(\d+)ms' | Select-Object -Last 1
        if ($fd) {
            $sec = if ($fd.Matches.Groups[1].Value) { [double]$fd.Matches.Groups[1].Value } else { 0 }
            $drawn += $sec * 1000 + [double]$fd.Matches.Groups[2].Value
        }
        Write-Host ("  {0} run {1}: {2} ms ({3})" -f $mode, ($i + 1), $t, $state)
    }
    return [ordered]@{ runs = $Runs; medianTotalMs = (Get-Median $total); totalMs = $total; medianFullyDrawnMs = (Get-Median $drawn) }
}

function Measure-Mem {
    Invoke-Sh 'input keyevent KEYCODE_HOME' | Out-Null
    # drawer opened once, as the budget says
    Invoke-Sh 'input swipe 540 1800 540 500 250' | Out-Null; Start-Sleep -Seconds 2
    Invoke-Sh 'input keyevent KEYCODE_HOME' | Out-Null
    Start-Sleep -Seconds 30
    $samples = @()
    for ($i = 0; $i -lt 3; ++$i) {
        $mi = Invoke-Sh "dumpsys meminfo $Package"
        $get = { param($name) $m = $mi | Select-String "^\s*${name}:\s+(\d+)" | Select-Object -First 1; if ($m) { [double]$m.Matches.Groups[1].Value / 1024 } else { $null } }
        $samples += [ordered]@{
            totalPssMb = & $get 'TOTAL PSS'; javaHeapMb = & $get 'Java Heap'; nativeHeapMb = & $get 'Native Heap'
            graphicsMb = & $get 'Graphics'; codeMb = & $get 'Code'
        }
        Start-Sleep -Seconds 5
    }
    return [ordered]@{
        medianTotalPssMb = Get-Median ($samples | ForEach-Object { $_.totalPssMb })
        medianJavaHeapMb = Get-Median ($samples | ForEach-Object { $_.javaHeapMb })
        samples = $samples
    }
}

function Measure-Frames([string]$scenario) {
    Invoke-Sh 'input keyevent KEYCODE_HOME' | Out-Null; Start-Sleep -Seconds 1
    Invoke-Sh "dumpsys gfxinfo $Package reset" | Out-Null
    if ($scenario -eq 'drag') {
        # Long-press the first cell, move in steps to the right edge, hold for two page turns, drop.
        $moves = (1..12 | ForEach-Object { "input motionevent MOVE $([int](125 + $_ * 75)) $([int](303 + $_ * 50)); " }) -join ''
        Invoke-Sh "input motionevent DOWN 125 303; sleep 0.8; $moves input motionevent MOVE 1070 900; sleep 1.9; input motionevent MOVE 700 900; sleep 0.3; input motionevent UP 700 900" | Out-Null
        Start-Sleep -Milliseconds 800
    }
    if ($scenario -eq 'folder') {
        # Needs a folder titled "Many" (device.ps1 -Cmd make_folder).
        $rcv = "$OF_APP_ID/dev.oneform.launcher.DebugReceiver"
        for ($i = 0; $i -lt 6; ++$i) {
            Invoke-Sh "am broadcast -n $rcv -a of.CMD --es cmd open_folder --es title Many" | Out-Null
            Start-Sleep -Milliseconds 700
            Invoke-Sh 'input keyevent KEYCODE_BACK' | Out-Null
            Start-Sleep -Milliseconds 600
        }
    }
    if ($scenario -eq 'popup') {
        for ($i = 0; $i -lt 6; ++$i) {
            Invoke-Sh 'input motionevent DOWN 540 2069; sleep 0.9; input motionevent UP 540 2069' | Out-Null
            Start-Sleep -Milliseconds 600
            Invoke-Sh 'input keyevent KEYCODE_BACK' | Out-Null
            Start-Sleep -Milliseconds 500
        }
    }
    for ($i = 0; $i -lt 6 -and $scenario -in @('pages', 'drawer'); ++$i) {
        if ($scenario -eq 'pages') {
            Invoke-Sh 'input swipe 900 1200 150 1200 200' | Out-Null; Start-Sleep -Milliseconds 700
            Invoke-Sh 'input swipe 150 1200 900 1200 200' | Out-Null; Start-Sleep -Milliseconds 700
        } else {
            Invoke-Sh 'input swipe 540 1800 540 500 250' | Out-Null; Start-Sleep -Milliseconds 900
            Invoke-Sh 'input keyevent KEYCODE_BACK' | Out-Null; Start-Sleep -Milliseconds 900
        }
    }
    $g = Invoke-Sh "dumpsys gfxinfo $Package"
    $num = { param($p) $m = $g | Select-String $p | Select-Object -First 1; if ($m) { [double]$m.Matches.Groups[1].Value } else { $null } }
    return [ordered]@{
        frames = & $num 'Total frames rendered: (\d+)'
        jankyPercent = & $num 'Janky frames: \d+ \(([\d.]+)%\)'
        p50Ms = & $num '50th percentile: (\d+)ms'
        p90Ms = & $num '90th percentile: (\d+)ms'
        p95Ms = & $num '95th percentile: (\d+)ms'
        p99Ms = & $num '99th percentile: (\d+)ms'
    }
}

$result = [ordered]@{ date = (Get-Date -Format s); package = $Package; component = $homeComponent; egl = $gpu; label = $Label }
if ($Baseline -or $All -or $Start -eq 'cold') { $result.coldStart = Measure-Start 'cold' }
if ($Baseline -or $All -or $Start -eq 'hot') { $result.hotStart = Measure-Start 'hot' }
if ($Baseline -or $All -or $Mem) { $result.memory = Measure-Mem }
if ($Baseline -or $All -or $Frames -eq 'pages') { $result.framesPages = Measure-Frames 'pages' }
if ($Baseline -or $All -or $Frames -eq 'drawer') { $result.framesDrawer = Measure-Frames 'drawer' }
if ($Frames -eq 'drag') { $result.framesDrag = Measure-Frames 'drag' }
if ($Frames -in @('folder', 'popup')) { $result["frames$Frames"] = Measure-Frames $Frames }
Invoke-Sh 'input keyevent KEYCODE_HOME' | Out-Null

New-Item -ItemType Directory -Force $OF_CAPTURES | Out-Null
$name = "perf-$(Get-Date -Format 'yyyyMMdd-HHmmss')-$($Package -replace '\W','_').json"
$json = $result | ConvertTo-Json -Depth 6
Set-Content -Path (Join-Path $OF_CAPTURES $name) -Value $json
Write-Host "[perf] wrote captures\$name"
$json
