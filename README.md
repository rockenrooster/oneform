# OneForm

A fast, quiet Android home screen. Open source (Apache-2.0), no account, no ads, no tracking.

**Status: release candidate (1.0.0-rc5).** Everything below works and has been measured on the emulator; 1.0 follows the
first weeks of daily use on a real phone (see `docs/PROGRESS.md`). Every build is published as a GitHub release and installed copies update
themselves.

## Install

1. On the phone, download [`oneform.apk`](https://github.com/rockenrooster/oneform/releases/latest/download/oneform.apk)
   and open it. Android asks once to allow installs from your browser or file manager.
2. Open OneForm and tap **Set as home app** (or Settings > Apps > Default apps > Home app).
3. Updates: Settings > System > Updates. OneForm checks GitHub for a newer build and shows a card at the top of its
   Settings; Android asks you to confirm each install. Your layout and settings stay.

Android 10 or later.

## What it does

- Home screen grids from 3 x 3 to 12 x 12, icon size and label options (one or two lines), side and top/bottom
  margins, optional half-cell (subgrid) positioning. Tablets and unfolded foldables start at 6 x 5 and rotate.
- Drag and drop with live reordering, edit mode, pages, a dock with an optional background and search pill.
- Folders (grid or stack preview, 3 to 5 columns, with or without a plate), app shortcuts from the long-press menu
  (and pinned shortcuts), widgets with resizing (by cell or half cell, then 1 dp fine-tuning of each edge) and repositioning.
- App drawer with instant fuzzy search (apps, shortcuts, Android's settings pages, a calculator, and contacts if you
  allow it), a frequent-apps row, sorting, adjustable background, hidden apps (optionally behind your screen lock).
- Icon packs (ADW, Nova and other formats, including calendar icons), icon shapes, themed icons, per-app labels and
  icons.
- Notification dots or counts (on icons, folders and in the drawer; the newest notification in the long-press menu).
- Gestures: swipe up, swipe down, double-tap, pinch and Home on home, each set to the drawer, search, notifications,
  quick settings, lock the screen, recent apps, edit mode, an app or a shortcut (locking and recents through an
  optional accessibility service that reads nothing).
- Work profile tabs with pause and resume; Android 15 private space with lock and unlock; optional icons on home for
  newly installed apps; a layout lock.
- Backup and restore: export and import the whole setup as one readable `.oneform` file, automatic backups (also
  copied daily to a folder you choose), undo for imports and resets, Android's own backup.
- Bring your home screen along: import a Nova Launcher, Lawnchair or Smart Launcher backup, during setup or later,
  or copy it straight from an installed launcher that shares its layout (most keep it private).
- Drag-free editing with TalkBack, switches and keyboards: move, add to folder, resize, remove, app info, uninstall.
- A home-app watchdog for phones that hand the home screen back to their own launcher after a restart, with notes for
  OnePlus, OPPO and realme (OxygenOS and ColorOS). OneForm starts before you unlock, so it stays your home app.

## Permissions and why

| Permission | Why |
|---|---|
| Query all packages | A launcher lists every launchable app and finds icon packs |
| Internet | Only the update check and the update download from this repository's GitHub releases; switch it off in Settings > System > Updates |
| Install packages (request) | Installing those updates; Android asks you each time |
| Notifications | Only for the optional home-app watchdog |
| Notification access (you grant it in Android's settings) | Notification dots; OneForm reads which apps have notifications. Installed from a file, Android first asks you to "Allow restricted settings" in OneForm's App info |
| Access hidden profiles | Showing your private space (Android 15) while OneForm is the home app |
| Biometric | Only for "Lock hidden apps" |
| Contacts (asked only if you switch it on) | Contacts in search |
| Accessibility service (you switch it on in Android's settings) | Only the lock-screen and recent-apps gestures; it receives no events and cannot read the screen |
| Expand status bar | The swipe-down gesture that opens notifications |
| Request delete packages | Uninstall from the long-press menu |
| Receive boot completed | Records boot milestones for the diagnostics page (home-app problems after a restart) |

## Build

Requirements: JDK 17 and the Android SDK with platform 37.2.

```
./gradlew :app:assembleDebug        # dev.oneform.launcher.debug, installs next to a release
./gradlew :app:testDebugUnitTest    # JVM tests
```

On Windows the project's scripts wrap these: `scripts\build.ps1`, `scripts\test.ps1`, `scripts\deploy.ps1`. Release
builds come from the GitHub workflow (`docs/RELEASE_PIPELINE.md`).

## Documents

- `docs/plan/PLAN.md`: decisions, architecture and the phase plan.
- `docs/design/DESIGN.md` and `docs/design/mockup.html`: the design specification.
- `docs/research/`: what was found about the platform (OnePlus home-app behaviour, widgets, icon packs, backup).
- `docs/PROGRESS.md`: what was built, measured and decided.

## Licence

Apache License 2.0; see `LICENSE`. Third-party libraries: `docs/LICENSES.md`.
