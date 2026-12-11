# Dot-source this from every script. Per-process environment for OneForm builds and emulator runs; it never changes
# system or user settings. Rules it implements: CLAUDE.md ("Rules").

$ErrorActionPreference = 'Stop'

$OF_ROOT = Split-Path -Parent $PSScriptRoot
$OF_JDK  = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot'   # JAVA_HOME on this PC may be stale
$OF_GIT  = 'C:\Program Files\Git\cmd\git.exe'                          # PATH git is an MSYS2 build
$OF_SDK  = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$OF_ADB  = Join-Path $OF_SDK 'platform-tools\adb.exe'
$OF_EMULATOR = Join-Path $OF_SDK 'emulator\emulator.exe'
$OF_AVDMANAGER = Join-Path $OF_SDK 'cmdline-tools\latest\bin\avdmanager.bat'
$OF_APP_ID = 'dev.oneform.launcher.debug'
$OF_HOME_ACTIVITY = "$OF_APP_ID/dev.oneform.launcher.home.HomeActivity"
$OF_AVD = 'OneForm_API35'
$OF_EMU_PORT = 5584   # adb port 5585: inside the range adb scans (5555-5585)
$OF_EMU_SERIAL = "emulator-$OF_EMU_PORT"
$OF_CAPTURES = Join-Path $OF_ROOT 'captures'

foreach ($p in @($OF_JDK, $OF_GIT, $OF_ADB)) {
    if (-not (Test-Path $p)) { throw "Missing tool: $p" }
}
$env:JAVA_HOME = $OF_JDK
$env:ANDROID_HOME = $OF_SDK

# --- CPU limit: at most 4 cores for everything this project runs on the PC ---------------------------------------
# This PowerShell process is confined to one logical CPU on each of 4 physical cores of one L3 domain (core 0 left
# free); every process it starts inherits that: Gradle and its daemon, the Kotlin compiler, the emulator. Per
# process only. (Ported from Trueform's scripts\env.ps1.)
$OF_JOBS = 4
if (-not ('OfCpuTopology' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
public static class OfCpuTopology {
    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool GetLogicalProcessorInformation(IntPtr buffer, ref uint length);
    public static void Read(List<ulong> cores, List<ulong> l3) {
        uint len = 0;
        GetLogicalProcessorInformation(IntPtr.Zero, ref len);
        if (len == 0) return;
        IntPtr buf = Marshal.AllocHGlobal((int)len);
        try {
            if (!GetLogicalProcessorInformation(buf, ref len)) return;
            int size = IntPtr.Size == 8 ? 32 : 24;
            int unionOffset = IntPtr.Size == 8 ? 16 : 8;
            for (int off = 0; off + size <= (int)len; off += size) {
                ulong mask = (ulong)Marshal.ReadIntPtr(buf, off).ToInt64();
                int relation = Marshal.ReadInt32(buf, off + IntPtr.Size);
                if (relation == 0) cores.Add(mask);
                else if (relation == 2 && Marshal.ReadByte(buf, off + unionOffset) == 3) l3.Add(mask);
            }
        } finally { Marshal.FreeHGlobal(buf); }
    }
}
'@
}
function Get-OfCpuMask([int]$Cores = $OF_JOBS) {
    $coreMasks = [System.Collections.Generic.List[uint64]]::new()
    $l3Masks = [System.Collections.Generic.List[uint64]]::new()
    [OfCpuTopology]::Read($coreMasks, $l3Masks)
    if ($coreMasks.Count -eq 0) { return [uint64]0 }
    $domains = if ($l3Masks.Count) { @($l3Masks) } else { @([uint64]::MaxValue) }
    for ($d = $domains.Count - 1; $d -ge 0; --$d) {
        $inDomain = @($coreMasks | Where-Object { ($_ -band $domains[$d]) -eq $_ })
        if ($inDomain.Count -lt $Cores) { continue }
        [uint64]$mask = 0
        foreach ($core in ($inDomain | Select-Object -Last $Cores)) {
            for ($bit = 0; $bit -lt 64; ++$bit) {
                if (($core -shr $bit) -band 1) { $mask = $mask -bor ([uint64]1 -shl $bit); break }
            }
        }
        return $mask
    }
    return [uint64]0
}
$ofMask = Get-OfCpuMask
$ofSelf = [System.Diagnostics.Process]::GetCurrentProcess()
[uint64]$ofCurrent = $ofSelf.ProcessorAffinity.ToInt64()
$ofBits = 0; for ($b = 0; $b -lt 64; ++$b) { if (($ofCurrent -shr $b) -band 1) { ++$ofBits } }
if ($ofMask -ne 0 -and $ofBits -gt $OF_JOBS) {
    $ofSelf.ProcessorAffinity = [IntPtr]::new([int64]$ofMask)   # never widened if already narrower
}

# --- git ---------------------------------------------------------------------------------------------------------
# The user's ~/.gitconfig points http.sslcainfo at a missing file: HTTPS goes through the Windows certificate store.
function Invoke-OfGit {
    & $OF_GIT -c http.sslBackend=schannel -c advice.detachedHead=false @args
    if ($LASTEXITCODE -ne 0) { throw "git $($args -join ' ') failed ($LASTEXITCODE)" }
}

# --- devices -----------------------------------------------------------------------------------------------------
# 'emu' (the default) is OneForm's own emulator. Other names come from the untracked scripts\devices.local.ps1
# ($OF_DEVICES, see devices.example.ps1); they are for the owner only: Claude sessions use the emulator.
$OF_DEVICES = @{}
$devicesFile = Join-Path $PSScriptRoot 'devices.local.ps1'
if (Test-Path $devicesFile) { . $devicesFile }

function Resolve-OfSerial {
    param([string]$NameOrSerial = 'emu')
    if ($NameOrSerial -eq 'emu' -or $NameOrSerial -eq $OF_EMU_SERIAL) { return $OF_EMU_SERIAL }
    if ($OF_DEVICES.ContainsKey($NameOrSerial)) { return $OF_DEVICES[$NameOrSerial] }
    return $NameOrSerial
}

function Test-OfEmulatorSerial([string]$Serial) { return $Serial -eq $OF_EMU_SERIAL }

function Invoke-OfAdb {
    param([Parameter(Mandatory)][string]$Serial, [Parameter(ValueFromRemainingArguments)][string[]]$Rest)
    & $OF_ADB -s $Serial @Rest
}

function Get-OfPid {
    param([string]$Serial = $OF_EMU_SERIAL, [string]$Package = $OF_APP_ID)
    return "$(& $OF_ADB -s $Serial shell pidof $Package)".Trim()
}

function Stop-OfApp {
    param([string]$Serial = $OF_EMU_SERIAL, [string]$Package = $OF_APP_ID)
    if ($Package -notlike 'dev.oneform.launcher*') { throw "refusing to stop $Package" }
    & $OF_ADB -s $Serial shell am force-stop $Package | Out-Null
}

function Get-OfForegroundActivity {
    param([string]$Serial = $OF_EMU_SERIAL)
    $line = (& $OF_ADB -s $Serial shell "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity:'") |
        Select-Object -First 1
    if ($line -match 'u0 (\S+)') { return $Matches[1].TrimEnd('}') }
    return ''
}

function Get-OfHomeActivity {
    param([string]$Serial = $OF_EMU_SERIAL)
    $line = (& $OF_ADB -s $Serial shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') |
        Select-Object -Last 1
    return "$line".Trim()
}

function Test-OfEmulatorRunning {
    $state = "$(& $OF_ADB -s $OF_EMU_SERIAL get-state 2>$null)".Trim()
    return $state -eq 'device'
}
