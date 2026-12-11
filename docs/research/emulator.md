# R2: emulator facts

Date: 2026-12-10. Depth: quick (commands run on `OneForm_API35`, image
`google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.043`, userdebug).

| Question | Answer |
|---|---|
| Does headless `-gpu host` work on this PC? | Yes. `-no-window -gpu host` boots (about 100 s cold, `-no-snapshot`) and renders on the host GPU (AMD Radeon RX 9070 XT, `hwui.renderer=skiagl`). It is the default in `scripts\emulator.ps1`. |
| Port | The plan's console port 5586 puts adb on 5587, outside the range adb scans (5555 to 5585); the emulator warns about it. OneForm uses console 5584 / adb 5585, serial `emulator-5584`. Other projects use 5560 and 5570. |
| FBE with a PIN? | `ro.crypto.type=file`, `ro.crypto.state=encrypted`: file-based encryption, so a PIN gives a real locked state before the first unlock. |
| `locksettings` syntax | `locksettings set-pin <PIN>`; `locksettings clear --old <PIN>`; `set-pin --old <OLD> <NEW>` to change. |
| Role commands | `cmd role get-role-holders android.app.role.HOME` works (it did not on the Motorola's Android 11). `cmd role add-role-holder android.app.role.HOME <pkg> 0` and `cmd package set-home-activity <component>` both set the default home. |
| The image launcher | `com.google.android.apps.nexuslauncher/.NexusLauncherActivity` holds the HOME role. It is **not** direct-boot aware: `cmd package query-activities --brief --query-flags 524288 -a MAIN -c HOME` returns only `com.android.settings/.FallbackHome` (priority -1000). |
| Recents component | `config_recentsComponentName` = `com.google.android.apps.nexuslauncher/com.android.quickstep.RecentsActivity`. |
