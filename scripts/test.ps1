# JVM unit tests, or the instrumented tests on the emulator.
#   scripts\test.ps1 [-Device emu] [-Filter <class or method>]
param([string]$Device = '', [string]$Filter = '')
. "$PSScriptRoot\env.ps1"
Push-Location $OF_ROOT
try {
    if (-not $Device) {
        $args2 = @('--max-workers=4', '--console=plain', ':app:testDebugUnitTest')
        if ($Filter) { $args2 += @('--tests', $Filter) }
        & .\gradlew.bat @args2
        if ($LASTEXITCODE -ne 0) { throw "unit tests failed" }
        return
    }
    $serial = Resolve-OfSerial $Device
    if (-not (Test-OfEmulatorSerial $serial)) { throw "$serial is not OneForm's emulator" }
    $env:ANDROID_SERIAL = $serial
    try {
        # Keep the app installed afterwards: AGP uninstalls it by default, which would reset the default home.
        $args2 = @('--max-workers=4', '--console=plain', ':app:connectedDebugAndroidTest',
            '-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true')
        if ($Filter) { $args2 += "-Pandroid.testInstrumentationRunnerArguments.class=$Filter" }
        & .\gradlew.bat @args2
        if ($LASTEXITCODE -ne 0) { throw "device tests failed" }
    } finally { Remove-Item Env:ANDROID_SERIAL -ErrorAction SilentlyContinue }
} finally { Pop-Location }
