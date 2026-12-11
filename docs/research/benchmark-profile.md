# R16: benchmarks and the baseline profile for a HOME app

Date: 2026-12-11. Depth: standard, answered mostly by measurement on the API 35 emulator.

Findings:
- The release APK already contained a 7 KB `assets/dexopt/baseline.prof` merged from the AndroidX libraries'
  own profiles, and `androidx.profileinstaller` came in transitively; but OneForm removes the androidx.startup provider
  (PLAN 6: it would run on the locked start path), so `ProfileInstallerInitializer` never ran and nothing installed the
  profile on a sideloaded install. Calling `ProfileInstaller.writeProfile(context)` directly is the documented
  alternative; OneFormApp does it 10 s after the unlock on the backup executor.
- AGP merges `app/src/main/baseline-prof.txt` (wildcard rules are allowed) with the libraries' profiles, expands the
  wildcards (19 rules -> 4,417 OneForm entries) and rewrites them through R8's renaming (final profile 11,684 lines,
  6.9 KB binary).
- Install and compile check: `am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n
  <pkg>/androidx.profileinstaller.ProfileInstallReceiver` -> result 1 (installed); `cmd package compile -m
  speed-profile -f` -> `[status=speed-profile]`.
- Measuring cold starts needs badges Off: Android rebinds the notification listener right after `am force-stop`, so
  the process is already alive and every "cold" run is WARM.
- Emulator cold start, staging, 10 runs each, medians: `verify` 449 ms vs `speed-profile` 448.5 ms; a second pair
  499.5 ms vs 484 ms. The difference is inside the run-to-run drift (about +-50 ms between pairs minutes apart). On
  this x86_64 emulator with host CPU, cold start is dominated by process start, binder calls (LauncherApps, icon
  database) and emulated-GPU rendering, not by interpreting OneForm's 2.6 MB dex. PLAN 12 acceptance 3 (15%) is not
  met on the emulator; the reason is recorded here and the profile stays, because ARM phones after a reboot or an
  update (no JIT warm-up) are where ahead-of-time compilation of the start path pays. The owner's 12R reading of
  Settings > System > Diagnostics shows it there.

Decision: no Macrobenchmark module (scripts\perf.ps1 measures the same on this emulator; a second toolchain is not
worth its upkeep for a one-person project); a hand-written broad profile plus ProfileInstaller after the unlock.
