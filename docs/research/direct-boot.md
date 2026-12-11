# R3: direct boot and HOME resolution

Date: 2026-12-10. Depth: standard (AOSP source, `android15-release` branch, plus experiments on `OneForm_API35`).
Blocks: keeping mitigation M1 as designed. **Result: M1 stands as designed.**

## Answers

| Question | Answer | Source |
|---|---|---|
| Which flags does `RootWindowContainer.resolveHomeActivity` pass? | `ActivityManagerService.STOCK_PM_FLAGS`, which is only `GET_SHARED_LIBRARY_FILES`: no direct-boot flags, so package manager matches direct-boot-aware components only while the user is locked. A home app that is not direct-boot aware does not exist for HOME resolution before the first unlock (cause C2). | `services/core/java/com/android/server/wm/RootWindowContainer.java` line 1494 ff.; `ActivityManagerService.java` line 565 |
| What restarts home after unlock when the pre-unlock home does not finish? | Nothing: `FallbackHome` finishes itself after unlock and home is started again; a real home that was already resumed stays. On the emulator OneForm's `HomeActivity` keeps its pid through the unlock and builds the home screen in place. | emulator runs, `captures\boot-test-*-oneform.txt` |
| Are encryption-unaware content providers installed into a process that started locked? | Yes, at unlock: `UserController.finishUserUnlocked` calls `installEncryptionUnawareProviders(userId)`. Providers that are direct-boot aware are installed at process start. androidx.startup's `InitializationProvider` inherits `directBootAware="true"` from OneForm's application, so it would run EmojiCompat, ProcessLifecycle and ProfileInstaller initialisers **before the unlock** at every cold start. OneForm removes the provider in the manifest (`tools:node="remove"`); profile installation will be triggered after unlock in phase 12. | `UserController.java` lines 775, 797, 3936; merged manifest of the phase 00 build |
| `AppWidgetHost` for a locked user | `AppWidgetServiceImpl` loads no widget state until `isUserUnlockingOrUnlocked`; host calls before the unlock return nothing useful. Widgets wait for `UnlockGate`. | `AppWidgetServiceImpl.java` lines 487, 567, 852 ff. |
| `LauncherApps` for a locked user | `LauncherAppsService` queries with `MATCH_DIRECT_BOOT_AWARE | MATCH_DIRECT_BOOT_UNAWARE`, so activity lists are complete even while locked; launching still waits for the unlock. OneForm only queries after the gate opens (conservative). | `LauncherAppsService.java` lines 610, 833, 1005 |
| Shortcuts while locked | Not checked in source; `ShortcutService` keeps shortcuts in credential-encrypted storage, so shortcut queries wait for the gate (phase 04). | n/a |

## Emulator evidence (phase 01)

- Direct-boot-aware build, PIN set, reboot: before the unlock the resumed activity is
  `dev.oneform.launcher.debug/dev.oneform.launcher.home.HomeActivity` (user `RUNNING_LOCKED`); no crash; the
  unlock guard never fired; after the unlock the same pid builds and binds the layout about 1.2 s later (debug
  build). The boot log shows `process_start unlocked=false`, `home_resume unlocked=false`, `locked_boot`, then
  `user_unlocked`, `boot_completed`. 3 of 4 runs PASS; the first run's home stayed empty after the unlock and
  could not be reproduced after logging was added (see PROGRESS, phase 01).
- About 15 s after boot, still locked, the system relaunches `HomeActivity` once (a configuration change the app
  cannot handle, most likely the theme overlays being applied). Same process; harmless.
- Control build (`-PofDirectBoot=false`): before the unlock `com.android.settings/.FallbackHome` is resumed and
  OneForm's process does not exist; after the unlock OneForm starts. This reproduces C2 and shows M1 removes it.
