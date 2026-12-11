# R9 (phase 10 part): notification badges

Date: 2026-12-11. Depth: standard: the `NotificationListenerService` reference, Launcher3-derived commits, and
emulator measurements. The restricted-settings part is in restricted-settings.md (phase 07).

Findings:
- Launcher3 counts a notification unless `Ranking.canShowBadge()` is false, it is a group summary, it has neither
  title nor text, or (default channel only) it is ongoing. `canShowBadge` already folds in the user's app and channel
  settings. The count uses `Notification.number` (at least 1).
  https://gerrit.omnirom.org/plugins/gitiles/android_packages_apps_Launcher3/+/d670b995d28615113687e432f6c098aa4cf7b303%5E%21
  https://gitlab.e.foundation/e/os/android_packages_apps_Trebuchet/-/commit/830578ff2299c04d1732d9474ef9a0984700d79b
  https://developer.android.com/reference/android/service/notification/NotificationListenerService.Ranking
- `requestUnbind()` (after `onListenerConnected`) lets the listener go while access stays granted;
  `requestRebind(ComponentName)` (static, safe while unbound) brings it back.
  https://developer.android.com/reference/android/service/notification/NotificationListenerService
- Deep link: `Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS` with
  `EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME` (API 30) opens OneForm's own access page (checked on API 35:
  `NotificationAccessDetailsActivity`); the listener list is the fallback.

Decisions (OneForm):
- Every ongoing notification is filtered, not only the default channel's (Launcher3): music, navigation and
  foreground services never leave a permanent dot. Table in `BadgeFilterTest`.
- Restricted settings: the card shows the App info steps when the app-op `android:access_restricted_settings` is not
  allowed (checked with `AppOpsManager.unsafeCheckOpNoThrow`, a public method); adb installs are exempt, so the
  emulator only shows the plain card.

Emulator measurements (API 35, debug build): post -> dot 215 to 241 ms (log line from the newest post time to the
publish on the main thread; acceptance 1 asks for 500 ms). Badges Off -> OneForm's listener leaves `dumpsys
notification`'s live list; Dots -> it is back and the existing notification shows again. Idle CPU with the listener
bound (staging): 0.02 s over 60 s.
