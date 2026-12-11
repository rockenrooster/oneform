# OneForm's own emulator (CLAUDE.md: emulator only). Other sessions' emulators are never touched.
#   scripts\emulator.ps1 -Create        create the AVD OneForm_API35 (Pixel 7, API 35, x86_64)
#   scripts\emulator.ps1 -Start [-Wipe] [-Gpu host|swiftshader_indirect] [-Window]
#   scripts\emulator.ps1 -Stop | -Status
param(
    [switch]$Create,
    [switch]$Start,
    [switch]$Stop,
    [switch]$Status,
    [switch]$Wipe,
    [switch]$Window,
    [ValidateSet('host', 'swiftshader_indirect', 'auto')][string]$Gpu = 'host',
    [int]$TimeoutSeconds = 240
)
. "$PSScriptRoot\env.ps1"

$avdDir = Join-Path $env:USERPROFILE ".android\avd\$OF_AVD.avd"

function Set-OfAvdConfig([hashtable]$Values) {
    $ini = Join-Path $avdDir 'config.ini'
    $lines = [System.Collections.Generic.List[string]]::new()
    $lines.AddRange([string[]](Get-Content $ini))
    foreach ($k in $Values.Keys) {
        $i = $lines.FindIndex({ param($l) $l -like "$k=*" })
        $line = "$k=$($Values[$k])"
        if ($i -ge 0) { $lines[$i] = $line } else { $lines.Add($line) }
    }
    Set-Content -Path $ini -Value $lines -Encoding ascii
}

if ($Create) {
    if (Test-Path $avdDir) { Write-Host "[emu] $OF_AVD exists"; return }
    'no' | & $OF_AVDMANAGER create avd -n $OF_AVD -k 'system-images;android-35;google_apis;x86_64' -d pixel_7
    if ($LASTEXITCODE -ne 0) { throw "avdmanager failed ($LASTEXITCODE)" }
    Set-OfAvdConfig @{
        'hw.cpu.ncore' = '2'; 'hw.ramSize' = '3072'; 'hw.keyboard' = 'yes'
        'disk.dataPartition.size' = '6G'; 'hw.gpu.enabled' = 'yes'; 'hw.gpu.mode' = 'auto'
    }
    Write-Host "[emu] created $OF_AVD"
    return
}

if ($Status) {
    if (Test-OfEmulatorRunning) {
        $boot = "$(& $OF_ADB -s $OF_EMU_SERIAL shell getprop sys.boot_completed)".Trim()
        Write-Host "[emu] $OF_EMU_SERIAL running, boot_completed=$boot, home=$(Get-OfHomeActivity)"
    } else { Write-Host "[emu] $OF_EMU_SERIAL not running" }
    return
}

if ($Stop) {
    if (Test-OfEmulatorRunning) {
        & $OF_ADB -s $OF_EMU_SERIAL emu kill | Out-Null
        Write-Host "[emu] $OF_EMU_SERIAL stopped"
    } else { Write-Host "[emu] $OF_EMU_SERIAL was not running" }
    return
}

if ($Start) {
    if (-not (Test-Path $avdDir)) { throw "no AVD: run scripts\emulator.ps1 -Create" }
    if (Test-OfEmulatorRunning) { Write-Host "[emu] already running"; return }
    $emuArgs = @('-avd', $OF_AVD, '-port', "$OF_EMU_PORT", '-no-audio', '-no-boot-anim', '-no-snapshot',
        '-cores', '2', '-gpu', $Gpu)
    if (-not $Window) { $emuArgs += '-no-window' }
    if ($Wipe) { $emuArgs += '-wipe-data' }
    New-Item -ItemType Directory -Force $OF_CAPTURES | Out-Null
    $log = Join-Path $OF_CAPTURES 'emulator.log'
    Start-Process -FilePath $OF_EMULATOR -ArgumentList $emuArgs -WindowStyle Hidden `
        -RedirectStandardOutput $log -RedirectStandardError "$log.err" | Out-Null
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 3
        if (-not (Test-OfEmulatorRunning)) { continue }
        if ("$(& $OF_ADB -s $OF_EMU_SERIAL shell getprop sys.boot_completed 2>$null)".Trim() -eq '1') {
            Write-Host "[emu] $OF_EMU_SERIAL booted (gpu $Gpu)"
            return
        }
    }
    throw "emulator did not finish booting in $TimeoutSeconds s (see $log)"
}

Write-Host 'Use -Create, -Start, -Stop or -Status.'
