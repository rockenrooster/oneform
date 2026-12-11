# Phase 12: Performance, hardening, release

Goal: the budgets of PLAN section 8 are met and guarded by automated benchmarks; the app is robust across the
supported versions; a signed release exists.

Research due: **R16** (Macrobenchmark and baseline profile for a HOME app) and the profile-plugin part of **R1**.

> Implementation notes (2026-12-11, recorded in docs/PROGRESS.md): T1's Macrobenchmark module was not built:
> `scripts\perf.ps1` already measures cold and hot starts, frames and memory on this emulator, and a second toolchain
> (benchmark plugin, `com.android.test` module) was not worth its upkeep. T2's profile is hand-written wildcard rules in
> `app/src/main/baseline-prof.txt` (the app is one small dex), installed by `OneFormApp` with
> `ProfileInstaller.writeProfile` after the unlock. T3 trims the icon cache at `TRIM_MEMORY_BACKGROUND`, not
> `UI_HIDDEN` (which fires on every app launch). T5's release key and repository were made in phase 10 at the owner's
> request (docs/RELEASE_PIPELINE.md).


## Tasks

### T1. `:benchmark` module (Macrobenchmark)
- `com.android.test` module targeting `:app` (`benchmark` build type based on `release`, debug key, `profileable`).
- `StartupBenchmark`: cold (`StartupMode.COLD`, start with the HOME intent) and hot (launch another app, press Home)
  with `StartupTimingMetric`; `FrameBenchmark`: page swipes, drawer open/close, drawer fling, folder open/close with
  `FrameTimingMetric`; `TraceSectionMetric` for `of.bindFirst`, `of.loadApps`, `of.search`.
- Emulator runs need the instrumentation argument that suppresses the emulator error (R16); results are stored as
  JSON under `captures\benchmark\` and compared by `scripts\perf.ps1 -Bench` with the previous run (fail above 10%).

### T2. Baseline and startup profile
`BaselineProfileGenerator` covering cold start, first page bind, drawer open and fling, search, folder open, a
drag, opening Settings. Profile checked in (`app/src/main/baseline-prof.txt`) and installed by `profileinstaller`.
Measure cold start with and without it (`CompilationMode.None` vs `Partial`); record both.

### T3. Memory audit
- `scripts\perf.ps1 -Mem` scenarios: rest; after the drawer; after ten drawer flings; after Settings; with ten
  widgets; after 100 drag operations; after 50 launches and returns. No scenario grows without bound; Java heap and
  total PSS within PLAN section 8.
- Heap dump (`am dumpheap`) of the staging build at rest: no leaked `Activity`, `View` or `Bitmap` beyond the
  cache budget; fix what it shows.
- `onTrimMemory`: drop the icon LRU at `UI_HIDDEN` and above except items on screen; verify the next return home
  still shows a complete first frame.
- On an API 37 image if one is installed (PLAN question 2): `am memory-limiter status` and a run under a manual
  limit near the budget.

### T4. Robustness
- StrictMode clean in debug for a full session; `scripts\boot-test.ps1` ten times in a row; 500 random drags and
  taps with `adb shell monkey -p dev.oneform.launcher.debug --pct-syskeys 0 -v 5000` without a crash or an
  inconsistent database (`dump` validates: no overlap, containers exist, ranks dense).
- Process death in every state (`am kill` with the drawer open, a folder open, mid-drag, in edit mode, during a
  widget add, during an import): the next start is consistent.
- Version pass: every `SDK_INT` branch in `ui/Compat.kt` reviewed; lint `NewApi` and `InlinedApi` clean. If the
  owner allowed more images (PLAN question 2): the phase 01 to 10 scripted checks on API 36 (predictive back,
  edge-to-edge) and API 30.
- Rotation and a 600 dp wide emulator configuration (`wm size`, `wm density`): nothing overlaps or is unreachable.

### T5. Release
- R8 rules reviewed (no reflection besides the status-bar call; keep rules minimal); release APK size recorded.
- Release key: `scripts\release-key.ps1` (ported from Trueform) generates it **once** into `keys\` (git-ignored);
  it never overwrites an existing key. The owner backs it up before anything is published. The package id and key
  never change afterwards.
- `README.md` (what it is, screenshots from phase 11 captures, build instructions, permissions and why, the
  OxygenOS notes) and `docs/LICENSES.md`. A `LICENSE` file and a repository only after PLAN questions 1 and 5.
- Owner step: install the release build on the 12R, make it the home app, run PLAN section 5.5, and read
  Settings > System > Diagnostics > Performance; record the numbers and the diagnosis in `docs/PROGRESS.md`, and
  revise PLAN section 5 and the onboarding card if the result differs.

## Acceptance
1. PLAN section 8, every row: measured, recorded, within budget or the budget re-based with a written reason.
2. `scripts\perf.ps1 -Bench` runs the whole benchmark suite on the emulator and reports a comparison table.
3. Cold start with the baseline profile is at least 15% faster than without (emulator), or the reason is recorded.
4. Memory scenarios are flat; the heap dump shows no leak.
5. Ten consecutive boot tests pass; the monkey run ends without crash and with a valid database.
6. Release APK at most 3 MB, no native libraries, `targetSdkVersion 36`, signed with the release key;
   `apksigner verify --print-certs` output recorded (certificate digest only).
7. The owner's 12R result is recorded, or explicitly marked pending.

## How to test
- Everything here is measurement on the staging or benchmark build on the emulator, through `scripts\perf.ps1`,
  `scripts\boot-test.ps1` and the `:benchmark` connected tests (`scripts\test.ps1 -Device emu -Bench`).
- All emulator numbers are relative baselines (PLAN section 8); the only real-device numbers are the owner's.
