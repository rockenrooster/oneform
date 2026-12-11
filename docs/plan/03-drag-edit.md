# Phase 03: Drag-and-drop and edit mode

Goal: the layout is editable by hand: pick up, move with push-aside, move between pages and dock, add from the drawer,
remove with undo; edit mode with the live grid panel.

Design: DESIGN 4 (drag, reorder, drop, edit-mode rows), 5 (conflicts), 6 (all of it); mockup F03, F04.
Research due: **R12** (Launcher3 reorder and accessibility drag) and **R14** (predictive back) before T2.

## Tasks

### T1. Solver (`core/grid/GridSolver`, JVM only)
`solve(desired: CellRect, items, draggedId, pushDir): Solution?` with the strategy order of PLAN 6.6 (free, push
cascade in four directions, relocate nearest, invalid). `Solution(moves)`; deterministic; no allocation per call
beyond the result. Dock variant: one row, swap rule.

### T2. Drag system (`drag/`)
- `DragController`: start from an `IconView` (long-press) or immediately in edit mode; tracks the finger on
  `DragLayer`; cancel on Back, second pointer, `ACTION_CANCEL`.
- `DragView`: bitmap of the item, scale 1.12, shadow, touch offset kept.
- `DropTarget` implementations: `Workspace`/`CellLayout`, `Dock`, the top panel's Remove and Uninstall.
- `ReorderController`: hover dwell (120 ms), preview animation of `Solution.moves`, revert, commit in one
  transaction; landing outline; folder zone detection is stubbed until phase 04.
- Page-edge scroll and new-page creation; drag from the drawer (drawer closes under the item).

### T3. Undo (`home/Snackbar`, `model/UndoStack`)
One snackbar component (DESIGN 3). `UndoStack` holds the inverse of the last destructive transaction (re-insert
rows, restore positions). Used now for remove and grid change; later phases add their own entries.

### T4. Edit mode (`home/EditModeController`)
Enter by long-press on empty space or pinch-in; pages at 0.88 with outline and grid dots (half-cell dots only when
`subgrid` is on); page chips (default page, delete page); "+" page; tray (Widgets disabled until phase 05, Wallpaper
opens the system picker, Grid, Settings). Grid panel: columns and rows steppers, icon size slider, subgrid switch;
live `GridMigration` preview with "N items move"; Done (writes an automatic backup once phase 08 exists; until then
only the undo entry), Cancel. Tap-select with the chip row (Remove).

### T5. Accessibility hooks (first pass; audit in phase 11)
Custom actions on `IconView`: Move (lists valid destinations as virtual targets), Remove. Announcements for results.

### T6. Haptics and states
Per DESIGN 6 (haptics table) and 2.7 (drop targets, tray buttons, steppers).

## Acceptance
1. Long-press lifts an icon with haptic and popup-less drag for now; moving over an occupied cell pushes neighbours
   aside after the dwell; leaving restores them; dropping commits; a kill-and-restart shows the same layout.
2. With subgrid off items snap to whole cells; with it on, to half cells. Toggling it moves nothing.
3. Dragging to a screen edge turns the page after 500 ms; dragging past the last page creates one; an emptied
   trailing page disappears when the drag ends.
4. Dock: reorder inside, move in and out; a full dock swaps as specified.
5. Remove shows "Removed <name>" with Undo; Undo restores the exact cell. Back or a second finger cancels a drag
   with nothing written.
6. Edit mode: grid 5 x 6 to 6 x 7 and back through the panel previews live, reports moved items, Cancel restores
   exactly, Done followed by Undo restores exactly.
7. With TalkBack on, Move and Remove work without dragging and are announced.
8. No frame over 32 ms during a drag across three pages (staging).

## How to test
- JVM: `GridSolverTest`: fixed cases (free, single push, cascade, blocked by the edge, relocate, invalid) and
  property tests over random layouts (no overlap, in bounds, sizes preserved, dragged item at the desired rect,
  untouched items do not move in the relocate strategy).
- Emulator, debug: scripted drags with `adb shell input draganddrop x1 y1 x2 y2 <ms>` (or `input swipe` with a long
  duration after a `motionevent DOWN` hold) and `dump` comparisons; reboot persistence.
- Emulator, instrumented: `DragFlowTest` (UiAutomator): move, cross-page, remove + undo, cancel.
- TalkBack: enable with `adb shell settings put secure enabled_accessibility_services …` on the emulator; run the
  actions by hand once and note the result in `docs/PROGRESS.md`.
- Staging: `scripts\perf.ps1 -Frames drag`.
