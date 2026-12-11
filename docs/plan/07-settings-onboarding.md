# Phase 07: Settings, onboarding, default-home reliability

Goal: every existing preference has a place in a flat settings UI with live previews; first run walks through
becoming the home app; the OnePlus mitigations M2, M4 and M5 exist.

Design: DESIGN 12 (settings), 9 (onboarding), 11 (states), 2.7 (states); mockup F09, F10, F11, F12.
Research due: **R4** (OnePlus evidence; updates DESIGN 9 copy and PLAN 5) and the restricted-settings part of **R9**.

## Tasks

### T1. Settings shell (`settings/`, Compose + Material 3)
- `SettingsActivity`: root list (ten rows with icon, title, live summary), filter field over a flat index of every
  setting (name, page, key), own tiny back stack (`SaveableStateHolder` + `AnimatedContent`, as Trueform; no
  Navigation library), predictive back.
- Theme: `dynamicLightColorScheme`/`dynamicDarkColorScheme` on API 31+, the Harbor palette below; type scale from
  DESIGN 2.1.
- Shared row components: `SwitchRow`, `StepperRow`, `SliderRow` (5% steps, value label), `ChoiceRow` (segmented up
  to four, chooser sheet above), `ActionRow`, `StateCard`. One clickable modifier `ofClickable` implementing
  DESIGN 2.7 (pressed 12%, hover 8%, focus ring) used by every row and button.
- Changes write `Prefs` at once; `HomeActivity` reacts through the `Settings` snapshot (same process).

### T2. Pages that have backing features now
Home screen (columns, rows, subgrid, page indicator, wallpaper scrolling, lock layout placeholder), Dock (count,
labels, background, search pill), App drawer (columns, sort, frequent row, keyboard with drawer, background),
Icons and labels (icon size home and drawer, label size, colour, backing, lines; shape, pack and themed arrive in
phase 09), Folders (preview style, columns), Search (sections, hand-off rows), System (below). Gestures,
Notification badges and Backup pages exist with their rows disabled and a one-line "Available in a later version"
until phases 08 and 10 fill them.
Live previews: `AndroidView` hosting the real `CellLayout` (first page, scaled), a dock strip, four real icons, a
folder icon; pinned at the top of the page.

### T3. Onboarding (`settings/OnboardingActivity`)
Three screens per DESIGN 9: set as home app (`RoleManager.createRequestRoleIntent(ROLE_HOME)`; result handled),
starting layout (fresh, or "A OneForm backup" disabled until phase 08), optional cards. `OemInfo.isOplus`
(`Build.MANUFACTURER` in OnePlus, OPPO, realme) gates the OxygenOS card. The launcher-icon entry opens onboarding
while OneForm is not the home app, otherwise Settings. One-time hint line on home after "Done".

### T4. Default-home watchdog (`boot/DefaultHomeMonitor`) = PLAN M2
- Persist `wasHomeRole` (device-protected prefs) whenever `HomeActivity` resumes with the role held.
- Check at `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, unlock and resume; log every check to `BootLog`.
- If the role was held and is now lost: when the opt-in setting is on, post one notification (channel "Home app",
  `POST_NOTIFICATIONS` requested when the switch is turned on) whose tap opens an activity that launches the role
  request. Then clear `wasHomeRole`, so one loss produces one notification, also when the user changed the home app
  on purpose.
- Never loops, never auto-launches anything in the background.

### T5. System page and diagnostics = PLAN M5
Home-app status card and button; watchdog switch; haptics; reduce motion; version; licences.
Diagnostics: current role holder, resolved HOME activity (both direct-boot flags), `startedLocked`, device and OS
build, navigation mode; the boot log with Share (plain text through `ACTION_SEND`); Performance: last cold-start
time, and frame statistics collected with `Window.addOnFrameMetricsAvailableListener` while the page is open
("Measure for 10 s", then return to home and come back).

## Acceptance
1. Fresh install on the emulator: opening OneForm from the image's launcher shows onboarding; "Set as home app"
   shows the system dialog; accepting ends on OneForm's home with the hint line.
2. Every control changes home immediately; the previews match the real home; no Save button exists.
3. The filter finds "subgrid", "columns", "keyboard" and jumps to the right page with the row highlighted.
4. Root summaries are correct after each change.
5. Watchdog on the emulator: with OneForm as home and the switch on, run
   `adb shell cmd role add-role-holder android.app.role.HOME <image launcher package>` and reboot: the notification
   appears after boot; tapping it opens the role dialog; `BootLog` shows the lost-role line. With the switch off:
   only the log line.
6. On the emulator the OxygenOS card is absent; with the debug override `set --es key debug.forceOplus --es value 1`
   it appears with the DESIGN 9 text.
7. Diagnostics shows correct values and the shared log is readable.
8. TalkBack reads every row with its value; all targets are at least 48 dp; font scale 200% does not clip.
9. Memory: open every settings page, return home, wait 30 s: PSS is within 10 MB of the value before (staging).

## How to test
- JVM: `SettingsIndexTest` (every `Prefs` key appears in exactly one page and in the filter index);
  `DefaultHomeMonitorTest` (state table: held/lost x opted in/out x user-initiated).
- Emulator, debug: instrumented `OnboardingFlowTest` and `SettingsFlowTest` (UiAutomator for the system dialogs);
  the scripted watchdog check in acceptance 5; `scripts\boot-test.ps1` again (onboarding and the monitor must not
  touch credential storage while locked).
- Staging: `scripts\perf.ps1 -Mem` before and after Settings.
- Owner (not blocking the phase): PLAN section 5.5 on the 12R once a staging or release build is on it.
