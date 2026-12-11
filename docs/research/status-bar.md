# R10: status-bar actions (notification shade, quick settings)

Date: 2026-12-11. Depth: quick: web search plus the decisive emulator check.

- There is no public API to open the shade from an app. Lawnchair, Kvaesitso and most launchers call the hidden
  `StatusBarManager.expandNotificationsPanel()` (and `expandSettingsPanel()` for quick settings) by reflection, with
  the normal permission `EXPAND_STATUS_BAR`. `collapsePanels` became unusable for apps on API 31 (it needs the
  signature permission `STATUS_BAR`), which is what most "reflection stopped working" reports are about.
  https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces
  https://developer.android.com/about/versions/15/changes/non-sdk-15
- Emulator (API 35, targetSdk 36), from logcat:
  `Accessing hidden method Landroid/app/StatusBarManager;->expandNotificationsPanel()V (unsupported,test-api, reflection, allowed)`
  and `...->expandSettingsPanel()V (unsupported, reflection, allowed)`. "Unsupported" is the greylist that stays
  callable for every target SDK. Both opened the shade (`mCurrentFocus=NotificationShade`, quick settings fully
  expanded).
- The other route, an accessibility service with `GLOBAL_ACTION_NOTIFICATIONS`, needs a user-granted accessibility
  service (restricted for sideloaded apps); not used.

Decision: `gestures/SystemActions` uses the reflective calls inside try/catch; any failure shows "Not available on
this device" (checked with the debug switch `fail_statusbar`). R8 needs no keep rule (framework names are not
renamed). OEM builds may change this; the 12R check covers OxygenOS.
