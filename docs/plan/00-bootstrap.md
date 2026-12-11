# Phase 00: Bootstrap

Goal: a project that builds debug, staging and release APKs from the command line on this PC, runs on OneForm's own
emulator, and has the scripts every later phase relies on. No features.

Reference projects (read, do not edit): `D:\Stuff\DevFolder\AndroidApps\Trueform` (Gradle files, `scripts\env.ps1`,
`build.ps1`, `deploy.ps1`, `test.ps1`, `device.ps1`, `.gitignore`, `.gitattributes`, `CLAUDE.md`).

Research due: **R1** (versions) before T2; **R2** (emulator facts) before the exit checks.

## Tasks

### T1. Repository
1. `git init -b main` in `D:\Stuff\DevFolder\OneForm` (it already holds `docs/`). No remote, no `LICENSE`, no push
   (PLAN section 11, question 1). Commits use the owner's GitHub noreply address, as Trueform does.
2. `.gitignore`: `/.gradle/ /build/ /app/build/ /benchmark/build/ /.kotlin/ /local.properties /keys/ *.keystore *.jks
   *.p12 *.pfx /scripts/devices.local.ps1 /captures/ /.idea/ *.iml *.log`.
3. `.gitattributes`: `* text=auto eol=lf`; `*.bat *.cmd *.ps1` crlf; binary for `*.png *.jpg *.webp *.jar *.oneform`.
4. `CLAUDE.md` (short): start with `docs/plan/PLAN.md`, `docs/design/DESIGN.md`, `docs/PROGRESS.md`; the rules below.
   - Emulator only (`OneForm_API35`, `emulator-5584`); never touch other sessions' emulators or any phone.
   - Builds and tests through `scripts\*.ps1` (4 cores, `--max-workers=4`); never `gradlew --stop`.
   - Development id `dev.oneform.launcher.debug`; smoothness and memory are judged on the staging build only.
   - Git through `Invoke-OfGit`; push only when the owner asks; never read, print or commit `keys/`.
   - UI rule: human readable, space-efficient, clear pressed, focused and hover states (DESIGN 2.7).
   - When the plan is wrong, fix the plan file in the same commit and note it in `docs/PROGRESS.md`.

### T2. Gradle project
1. Copy the wrapper from Trueform unchanged (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`: Gradle 9.6.1, SHA-256 pinned).
2. `settings.gradle.kts` as Trueform's with `rootProject.name = "OneForm"`, `include(":app")`.
3. Root `build.gradle.kts`: the same buildscript pin of `kotlin-gradle-plugin:2.4.21`; plugins
   `com.android.application` and `org.jetbrains.kotlin.plugin.compose`, `apply false`. Never
   `org.jetbrains.kotlin.android`.
4. `gradle.properties`: Trueform's six lines.
5. `gradle/libs.versions.toml`: `agp 9.5.1`, `kotlin 2.4.21`, `composeBom 2026.11.01`, `activityCompose 1.13.0`,
   `coroutines 1.11.0`, `core 1.19.1`, `profileinstaller 1.4.1`, `junit 4.13.2`, `androidxTestRunner 1.7.0`,
   `androidxTestCore 1.7.0`, `androidxTestExtJunit 1.3.0`, `uiautomator 2.3.0`, plus `recyclerview` and
   `dynamicanimation` from R1. Libraries: `compose-bom`, `compose-ui`, `compose-foundation`, `compose-material3`,
   `compose-ui-tooling-preview`, `compose-ui-tooling` (debug), `activity-compose`, `coroutines-android`,
   `recyclerview`, `dynamicanimation`, `core`, test libraries. No `material-icons-extended`.
6. `app/build.gradle.kts`:
   - `namespace` and `applicationId` `dev.oneform.launcher`; `compileSdk { version = release(37) { minorApiLevel = 2 } }`;
     `minSdk = 29`; `targetSdk = 36`. **No `ndk` block and no `abiFilters`.**
   - `versionCode` from `OF_BUILD_NUMBER` (else 1), `versionName = "0.1.0"`, `buildConfigField` `BUILD_NUMBER`, `COMMIT`.
   - `manifestPlaceholders["directBootAware"] = (project.findProperty("ofDirectBoot") != "false").toString()`
     (phase 01 control experiment: `-PofDirectBoot=false`).
   - Signing from `OF_KEYSTORE`, `OF_KEYSTORE_PASSWORD`, `OF_KEY_ALIAS`, `OF_KEY_PASSWORD`; the debug key when unset.
   - Build types exactly as Trueform: `debug` (`.debug`, `-debug`), `release` (R8, shrink resources,
     `proguard-android-optimize.txt` + `proguard-rules.pro`), `staging` (`initWith(release)`, `.debug`, `-staging`,
     debug key, `proguard-staging.pro`, `matchingFallbacks += "release"`, source set adds `src/debug/java`,
     `src/debug/res` and the debug manifest).
   - Java 17; `buildFeatures { compose = true; buildConfig = true }`; `testOptions.unitTests.isReturnDefaultValues = true`.
   - `proguard-rules.pro`: `-keepattributes SourceFile,LineNumberTable`. `proguard-staging.pro`: keep `DebugReceiver`.

### T3. App shell
- `OneFormApp : Application` creating `AppGraph` (plain class, `lazy` members, empty for now).
- `home/HomeActivity : Activity` with a `TextView` showing the name and `BuildConfig.BUILD_NUMBER`. Manifest entry with
  the HOME filter and attributes listed in phase 01 T2 (so the emulator can already select it).
- `settings/SettingsActivity : ComponentActivity` (Compose, one text), exported, `MAIN`/`LAUNCHER`, label "OneForm".
- Themes in `res/values/themes.xml`: `Theme.OneForm.Home` (parent `android:Theme.Material.Light.NoActionBar`;
  `windowShowWallpaper` true, transparent `windowBackground`, transparent system bars, no enforced bar contrast,
  cut-out mode `shortEdges`), `Theme.OneForm.Settings` (parent `android:Theme.Material.Light.NoActionBar`).
- Temporary adaptive launcher icon (final icon: phase 11).
- `src/debug`: `DebugReceiver` (action `of.CMD`, extra `cmd`), command `dump` returning
  `{"build":…,"unlocked":…,"roleHeld":…}` as the broadcast result data and as log tag `OFSTATE`.

### T4. Scripts (PowerShell 7, `scripts\`)
- `env.ps1`: from Trueform's, renamed `Of…`: `$OF_ROOT`, `$OF_JDK`, `$OF_GIT`, `$OF_SDK`, `$OF_ADB`,
  `$OF_EMULATOR` (`emulator\emulator.exe`), `$OF_AVDMANAGER` (`cmdline-tools\latest\bin\avdmanager.bat`),
  `$OF_APP_ID = 'dev.oneform.launcher.debug'`, `$OF_AVD = 'OneForm_API35'`, `$OF_EMU_PORT = 5584`,
  `$OF_EMU_SERIAL = 'emulator-5584'`; sets `JAVA_HOME`, `ANDROID_HOME`; **the 4-core affinity block copied whole**;
  `Invoke-OfGit` (schannel); `Get-OfPid`; `Stop-OfApp` (refuses other packages). `Resolve-OfSerial`: `emu` (default)
  is the emulator serial; any other name comes from the optional untracked `scripts\devices.local.ps1`
  (commit `devices.example.ps1` with made-up serials). No lock files: the emulator is OneForm's own.
- `emulator.ps1 -Create | -Start [-Wipe] [-Gpu host] | -Stop | -Status`:
  create with `avdmanager create avd -n OneForm_API35 -k "system-images;android-35;google_apis;x86_64" -d pixel_7`,
  then set `hw.cpu.ncore=2`, `hw.ramSize=3072`, `hw.keyboard=yes`, `disk.dataPartition.size=6G` in `config.ini`;
  start with `-port 5584 -no-window -no-audio -no-boot-anim -no-snapshot -cores 2 -gpu <host|swiftshader_indirect>`
  (R2 decides the default), wait for `sys.boot_completed`; stop with `adb -s emulator-5584 emu kill`.
- `build.ps1 [-Config debug|staging|release] [-Task] [-Clean] [-NoDirectBoot]` (adds `-PofDirectBoot=false`).
- `deploy.ps1 [-Device emu] [-Config debug|staging] [-NoStart] [-SetHome]`: `adb install -r -t`; `-SetHome` makes it
  the default home on the emulator (command from R2). Refuses a non-emulator serial unless `-Phone` is given (owner use).
- `test.ps1 [-Device emu] [-Filter]`: JVM tests without `-Device`; `connectedDebugAndroidTest` with it
  (`leaveApksInstalledAfterRun=true`).
- `device.ps1 -Cmd <cmd> [-Extra …]`: sends the debug broadcast, prints `OFSTATE : <json>`.
- `perf.ps1 -Baseline | -Start cold|hot | -Mem | -Frames <scenario> [-Package]`: PLAN section 8. Writes
  `captures\perf-<date>.json` and prints medians.

### T5. Reference measurements
With the emulator fresh: `perf.ps1 -Baseline` measures the image's own launcher (cold start x10, memory x3, frame
stats for a page swipe and an all-apps open/close). Record in `docs/PROGRESS.md`. These are the yardstick for PLAN
section 8.

### T6. Records
`docs/PROGRESS.md`: phase 00 entry (versions that built, APK sizes, emulator GPU mode, reference numbers, R1 and R2
results). Update PLAN section 7 if a version changed. First commit.

## Exit checks
- `scripts\build.ps1` for `debug`, `staging`, `release` succeed; the Gradle daemon stays on 4 cores.
- `aapt2 dump badging` on the release APK: `package: name='dev.oneform.launcher'`, `sdkVersion:'29'`,
  `targetSdkVersion:'36'`, and no native code of our own: the only `.so` is Compose UI's
  `libandroidx.graphics.path.so` (about 10 KB per ABI, all four ABIs; loaded only by Settings). Changed 2026-12-10:
  Compose ships it, so the original "no `native-code` line" check cannot hold.
- `scripts\emulator.ps1 -Start`, `scripts\deploy.ps1 -SetHome`: pressing Home on the emulator
  (`adb shell input keyevent 3`) shows the OneForm activity; `scripts\device.ps1 -Cmd dump` prints the JSON.
- `scripts\emulator.ps1 -Stop` leaves every other emulator running.
- Reference numbers are in `docs/PROGRESS.md`.

## Pitfalls
- "Cannot add extension with name 'kotlin'": `org.jetbrains.kotlin.android` was applied. Remove it.
- A dependency may demand a higher `compileSdk`; raise only `compileSdk`.
- The staging build is not debuggable: `logcat` lines may be dropped, which is why `DebugReceiver` returns its state
  as the broadcast result.
- Headless `-gpu host` may be unavailable; frame numbers taken with software rendering are comparable only with
  each other. Record the mode with every measurement.
