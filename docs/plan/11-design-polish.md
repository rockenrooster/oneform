# Phase 11: Design polish

Goal: the app matches `DESIGN.md` and `mockup.html` in look, motion and feel, and passes an accessibility audit.
Nothing new is built; everything is measured against the spec and corrected. Where the spec turns out wrong in the
hand, change the spec in the same commit.

Design: all of DESIGN; every mockup frame.
Research due: **R15** (launch animation options) before T2.

## Tasks

### T1. Frame-by-frame comparison
For each frame F01 to F12: put the emulator in the same state (debug commands `seed_mockup` for the layout and
`state --es name …`), capture with `adb exec-out screencap -p`, and compare with the mockup at 412 dp width.
Check the DESIGN 2.3 metrics with the layout bounds overlay (`adb shell setprop debug.layout true`): paddings, cell
sizes, icon and label sizes, radii, badge position, rail width, popup width, panel sizes. Record deviations and
fixes in `docs/PROGRESS.md` as a table (frame, expected, measured, fixed).

### T2. Motion tuning
Go through the DESIGN 4 table row by row with a screen recording at 60 fps (`adb shell screenrecord`) and a
debug option "Animation scale x5" (multiplies our own durations) to inspect each transition:
- durations and easings equal the tokens (one place: `ui/Tokens`), no ad-hoc values left in the code;
- finger-tracked motions (drawer, pages, drag, resize) have no dead zone beyond the slop and no jump on release;
- springs do not overshoot visibly where the spec says so;
- interrupted transitions reverse from their current position (open drawer, press Back mid-way; open folder, tap
  scrim mid-way; start a drag during a page settle);
- launch animation per R15; return to home has none of ours.
Reduced motion: with `adb shell settings put global animator_duration_scale 0` and with our own switch, every row
of the table follows the reduced-motion rule.

### T3. States audit (DESIGN 2.7)
Every interactive element, by list: icons (home, dock, folder, drawer, search results), page chips, tray buttons,
steppers, sliders, switches, popup rows and action buttons, drop targets, resize handles, rail letters, search
field buttons, hand-off rows, snackbar action, widget picker rows, every settings row and button, onboarding
buttons. For each: pressed (touch), focused (Tab and arrow keys on the emulator's keyboard), hover (emulator
mouse). Fix anything missing or low-contrast. The pressed state must appear on touch-down, not after the long-press
timeout.

### T4. Accessibility audit (DESIGN 10)
- TalkBack pass over home, drawer, search, folder, popup, edit mode, widget picker, settings, onboarding: every
  element has a label, a role and its value; nothing unlabeled is focusable; reading order is sensible.
- Drag-free editing complete: Move, Remove, Add to folder, Shortcuts, App info, Uninstall on items; Resize actions
  on widgets; page actions; announcements for every result.
- Keyboard-only pass: reach and operate everything; Escape acts as Back; typing starts search.
- Font scale 130% and 200%, display size largest: no clipped or overlapping text; label rule of DESIGN 10 holds.
- Contrast: panel text at least 4.5:1 in both palettes and with three dynamic palettes (set three wallpapers);
  labels with Shadow and with Pill over a white, a black and a busy wallpaper.
- Touch targets: the Accessibility Scanner rule, checked with the layout bounds overlay; nothing under 48 dp.
- Timeouts use the recommended accessibility timeout.

### T5. Wording and final assets
All strings checked against DESIGN 8, 9 and 11 (plain, active, specific; no jargon); onboarding OxygenOS card text
final after R4. Final adaptive launcher icon with a monochrome layer. Empty, error and permission states of
DESIGN 11 each triggered once and captured.

## Acceptance
1. The deviation table has no open rows; every DESIGN 2.3 metric is within 1 dp on the emulator.
2. No duration or easing literal exists outside `ui/Tokens` (grep).
3. Every row of the DESIGN 4 table is demonstrated in a recording, normal and reduced.
4. Interrupting any transition never produces a jump or a stuck state (20 attempts each for drawer, folder, drag).
5. The states list in T3 is fully ticked for pressed, focused and hover.
6. A full layout edit session (add an app, move it, create a folder, add and resize a widget, remove something,
   undo) is completed with TalkBack only, and again with the keyboard only.
7. Font scale 200% and largest display size: no clipping in any captured screen.
8. Smoothness did not regress: `scripts\perf.ps1 -Frames` for pages, drawer, drawer_fling, folder, drag are within
   5% of phase 10 (staging).

## How to test
- Emulator, debug: capture and compare scripts (`scripts\capture.ps1 -Frame F03` wraps the state command and
  `screencap` into `captures\`); recordings with `screenrecord`.
- Instrumented: `A11yActionsTest` (performs each custom action through `AccessibilityNodeInfo` and checks the
  model), `StatesTest` (sends hover and focus events to a sample of views and checks the drawable state).
- Staging: frame statistics as in acceptance 8.
- Owner: look at the release build once on the 12R against the mockup; note anything that feels off (touch feel
  cannot be judged on an emulator).
