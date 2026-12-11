# OneForm launcher: notes for Claude sessions

Android home-screen launcher (Kotlin; custom Views for home and drawer, Compose only for settings and onboarding).

**Start here:** `docs/plan/PLAN.md` (decisions, architecture, research items), `docs/design/DESIGN.md` and
`docs/design/mockup.html` (the design every UI task builds against), then the current phase file in `docs/plan/`.
`docs/PROGRESS.md` records what was built, measured and decided.

## Rules

- **Emulator only.** OneForm's own AVD `OneForm_API35` on `emulator-5584` (`scripts\emulator.ps1`). Never touch
  other sessions' emulators or any physical phone. OnePlus 12R checks are steps the owner runs (PLAN 5.5).
- Builds and tests go through `scripts\*.ps1` (they dot-source `scripts\env.ps1`: 4 cores, Gradle
  `--max-workers=4`). Never run `gradlew --stop`. Run builds and tests when a step needs them as proof.
- Development uses `dev.oneform.launcher.debug`. Judge smoothness and memory on the staging build
  (`scripts\build.ps1 -Config staging`), never the debuggable one.
- Git through `Invoke-OfGit` (`C:\Program Files\Git\cmd\git.exe -c http.sslBackend=schannel`). Commit at working
  checkpoints; push only when the owner asks. Never read, print or commit anything under `keys/`.
- Small, focused changes; no unrelated edits; no destructive git commands unless asked.
- UI: human readable and space-efficient, with clear high-contrast pressed, focused and hover states on everything
  interactive (DESIGN 2.7). Visuals and motion come from DESIGN.md and the mockup; don't invent different ones.
- When the plan or design is wrong, fix the file in the same commit as the code and note it in `docs/PROGRESS.md`.
- Research assigned to the implementer (PLAN 12) is done before the phase that needs it, at the stated depth, and
  recorded in `docs/research/<topic>.md`.
