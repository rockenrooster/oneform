# R12: Launcher3 reorder and accessibility drag; R14: predictive back in a HOME activity

Date: 2026-12-11.

## R12 (standard)

Sources: AOSP Launcher3 `main`, `src/com/android/launcher3/celllayout/ReorderAlgorithm.java` (extracted from
`CellLayout` in 2023) and `src/com/android/launcher3/accessibility/LauncherAccessibilityDelegate.java`.
(`CellLayout.java` and `Workspace.java` were not reachable through gitiles `?format=TEXT` on this date.)

- `calculateReorder` tries, in order: a push solution (`findReorderSolution`), the closest empty space without moving
  anything (`closestEmptySpaceReorder`), and dropping in place (`dropInPlaceSolution`); the push solution wins when it
  keeps the item's full size.
- `rearrangementExists`: first `attemptPushInDirection` (push the intersecting views so that nothing travels through
  another item: a diagonal direction is split into its components; a straight one is tried, reversed, then the axes
  swapped), then `addViewsToTempLocation` (move the blockers as a block), then each blocker on its own
  (`addViewToTempLocation`).
- Determinism: the views are sorted by x, then y before the search ("results are deterministic on the views
  positions and not by the views hash").
- The push cluster grows with every view the leading edge would touch before each one-cell step.
- Accessibility actions: Remove, Uninstall, Add to workspace, Move (then drag-free target selection), Move to
  workspace, Resize (increase/decrease width/height), Deep shortcuts; each with a keyboard shortcut.

Applied in `core/grid/GridSolver`: free area -> push cluster (drag direction first, then its reverse, then the
other axis; the cluster grows with everything the next step would hit; steps of one cell, or half a cell with
subgrid) -> relocate each blocker to the free area nearest its origin -> invalid. Items are processed in reading
order. Property-tested (500 random layouts). Accessibility: `home/AccessibleMove` (Move with focusable targets,
Remove); Resize joins with widgets in phase 05.

## R14 (quick)

- With `enableOnBackInvokedCallback="true"` and target 36, `onBackPressed` is not called on API 33+; the app only
  sees Back through registered `OnBackInvokedCallback`s. With none registered, Back on a HOME activity that is the
  root of the home task does nothing: verified on the API 35 emulator (same pid, `HomeActivity` stays resumed).
- OneForm registers callbacks only while something is open: the drawer (`StateController`, an
  `OnBackAnimationCallback` on API 34+ that scrubs the drawer), edit mode (`PRIORITY_DEFAULT`), a drag
  (`PRIORITY_OVERLAY`, cancels the drag). Below API 33 `onBackPressed` applies the same order.
