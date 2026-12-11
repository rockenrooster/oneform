# Installs the built APK on the emulator and starts the home screen.
#   scripts\deploy.ps1 [-Device emu] [-Config debug|staging] [-NoStart] [-SetHome] [-Phone]
# -SetHome makes OneForm the default home app (fine on OneForm's own emulator).
# -Phone allows a non-emulator serial: the owner's use only.
param(
    [string]$Device = 'emu',
    [ValidateSet('debug', 'staging', 'release')][string]$Config = 'debug',
    [switch]$NoStart,
    [switch]$SetHome,
    [switch]$Phone
)
. "$PSScriptRoot\env.ps1"
$serial = Resolve-OfSerial $Device
if (-not (Test-OfEmulatorSerial $serial) -and -not $Phone) { throw "$serial is not OneForm's emulator (use -Phone)" }
$apk = Get-ChildItem (Join-Path $OF_ROOT "app\build\outputs\apk\$Config\*.apk") | Select-Object -First 1
if (-not $apk) { throw "no $Config APK: run scripts\build.ps1 -Config $Config" }
$pkg = if ($Config -ne 'release') { $OF_APP_ID } else { 'dev.oneform.launcher' }
$homeActivity = "$pkg/dev.oneform.launcher.home.HomeActivity"

& $OF_ADB -s $serial install -r -t $apk.FullName
if ($LASTEXITCODE -ne 0) { throw "install failed" }
if ($SetHome) {
    # API 29+: the HOME role. set-home-activity also updates the preferred activity on older images.
    & $OF_ADB -s $serial shell cmd role add-role-holder android.app.role.HOME $pkg 0 | Out-Null
    & $OF_ADB -s $serial shell cmd package set-home-activity $homeActivity | Out-Null
    Write-Host "[deploy] home: $(Get-OfHomeActivity $serial)"
}
if (-not $NoStart) {
    & $OF_ADB -s $serial shell input keyevent KEYCODE_WAKEUP | Out-Null
    if ($SetHome) {
        & $OF_ADB -s $serial shell input keyevent KEYCODE_HOME | Out-Null
    } else {
        & $OF_ADB -s $serial shell am start -W -n $homeActivity | Out-Null
    }
    Write-Host "[deploy] $pkg on $serial, pid $(Get-OfPid $serial $pkg)"
}
