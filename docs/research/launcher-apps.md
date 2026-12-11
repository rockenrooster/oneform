# R7: LauncherApps, install sessions, profiles, archiving

Date: 2026-12-11. Depth: standard: reference pages, Launcher3-derived commits (Trebuchet, BlissLauncher3), the
Android 15 enterprise page, and emulator checks on API 35 (the checks are the strongest evidence here).

## New installs (`ACTION_SESSION_COMMITTED`)
- Android sends `PackageInstaller.ACTION_SESSION_COMMITTED` explicitly to the default launcher when a session for a
  **new** install commits; extras `EXTRA_SESSION` (`SessionInfo`) and `Intent.EXTRA_USER`. For profiles with hidden
  items it goes to the main profile's launcher only if it holds `ACCESS_HIDDEN_PROFILES`.
  https://developer.android.com/reference/android/content/pm/PackageInstaller
- Launcher3's `SessionCommitReceiver` returns early unless `info.getInstallReason() == INSTALL_REASON_USER`; a later
  fix validates the intent because the receiver is exported (any app can send it).
  https://gitlab.e.foundation/e/os/android_packages_apps_Trebuchet/-/commit/9205a3035d6907a062016e624ca047326b593139
  https://gitlab.e.foundation/e/os/BlissLauncher3/-/commit/7e04887e5945c193bd5abf92ec6092b3a2295a04
- Emulator (API 35): `adb install` (reason 0) -> no broadcast acted on; `pm install --install-reason 4` of a new
  package -> the broadcast arrives, often **before** `LauncherApps.Callback.onPackageAdded` has refreshed the app
  list; `pm install -r` (update) -> nothing.
- OneForm: `InstallTracker` remembers user-reason commits for 10 minutes and matches them after each refresh; a
  match also needs a package first installed within the window and never updated (defeats forged broadcasts for old
  apps), launchable, not private-space, not already on home. While the package has launcher activities that the list
  doesn't show yet, it waits for the refresh (bug found on the emulator: it was dropped as "not launchable").
- Install progress: `LauncherApps.registerPackageInstallerSessionCallback` + `getAllPackageInstallerSessions`
  (`appPackageName`, `user`) gives progress for pending icons (DESIGN 11 ring).

## Work profile
- `LauncherApps.getProfiles()` lists the profiles the launcher may show; `UserManager.isQuietModeEnabled` /
  `requestQuietModeEnabled(enable, user)` pause and resume (the default launcher may call it; the system asks for
  credentials when needed). Paused profiles still list activities: OneForm hides them and shows "Work apps are
  paused" (DESIGN 11).
- Broadcasts: `ACTION_MANAGED_PROFILE_ADDED/REMOVED/AVAILABLE/UNAVAILABLE/UNLOCKED` (and on API 35 the generic
  `ACTION_PROFILE_*`), registered dynamically with `RECEIVER_NOT_EXPORTED` (system broadcasts still arrive).
- Emulator: `pm create-user --profileOf 0 --managed work`, `am start-user`, `pm install-existing --user N <pkg>`;
  pause and resume from the Work tab worked without a prompt (no work challenge set).

## Private space (API 35)
- Requirements: the home role and the normal permission `ACCESS_HIDDEN_PROFILES`; classify with
  `LauncherApps.getLauncherUserInfo(user).userType == UserManager.USER_TYPE_PROFILE_PRIVATE`.
  https://developer.android.com/work/versions/android-15
  https://source.android.com/docs/security/features/private-space
- Emulator: `pm create-user --profileOf 0 --user-type android.os.usertype.profile.PRIVATE Private`; OneForm sees
  `PRIVATE:11` while it is the home app and only `MAIN` when the Pixel launcher holds the role (acceptance 6).
  Lock and unlock through `requestQuietModeEnabled` (no prompt without a screen lock).
- `getPrivateSpaceSettingsIntent()` exists from **API 36** (lint `NewApi`, phase 12). On the API 35 image the call
  failed with NoSuchMethodError, which `runCatching` had turned into "null": the phase 10 note that Android refuses
  it was wrong (corrected 2026-12-11). On Android 15 third-party launchers had no way to open the private space
  settings (Issue Tracker 352276244; Niagara reports the same); OneForm shows the settings button on API 36+ only. The "hide private space" setting cannot be detected by third-party launchers (Android Authority).
  https://issuetracker.google.com/issues/352276244
  https://www.androidauthority.com/niagara-launcher-android-15-3474572

## Archived apps (API 35)
- `ApplicationInfo.isArchived`; archived apps stay in `getActivityList` with the system's cloud overlay by default
  (`LauncherApps.ArchiveCompatibilityParams.setEnableIconOverlay`, true by default); a launch through
  `startMainActivity` asks the installer to unarchive. Launcher3 treats archived as installed.
  https://developer.android.com/reference/android/content/pm/LauncherApps.ArchiveCompatibilityParams
  https://android.googlesource.com/platform/packages/apps/Launcher3/+/c475f22d8b%5E%21
- OneForm: `reconcile` includes `MATCH_ARCHIVED_PACKAGES` so archived apps' home icons are not deleted as
  uninstalled. Not exercised on the emulator (`pm archive` needs an installer that supports unarchival).

## Suspended apps
- `ApplicationInfo.FLAG_SUSPENDED` on the activity's application info; `LauncherApps.Callback.onPackagesSuspended`.
  A launch shows the system's explanation by itself. OneForm draws them at 40%, desaturated (DESIGN 11).
