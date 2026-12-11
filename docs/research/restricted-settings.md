# R9 (phase 07 part): restricted settings for sideloaded installs

Date: 2026-12-11. Depth: standard, web search plus one emulator check. The badge part of R9 is due in phase 10.

Findings:
- Android 13+ blocks Notification Listener and Accessibility access for apps it considers sideloaded: installed by an
  app that did not use the session-based install API, or (Android 14+) from a local or downloaded file. The toggle
  is greyed out with "Restricted setting". (Kaspersky blog; Chrome Unboxed; F-Droid issue 2680; Lawnchair docs.)
  https://kaspersky.com/blog/android-restricted-settings/49991
  https://gitlab.com/fdroid/fdroidclient/-/issues/2680
  https://docs.lawnchair.app/troubleshooting/restricted-settings
- Unlock path: App info for the app -> three-dot menu -> "Allow restricted settings" (confirm with the screen lock),
  then return and grant the access. The menu entry appears only after the app has asked for the restricted
  permission once. Matches DESIGN 11's planned two-step card.
- Android 15: restricted settings also cover device admin, overlays, usage access, and the Dialer and SMS roles;
  Enhanced Confirmation Mode (an allowlist instead of the install API) was announced but reported as not enabled at
  release. (Android Authority, 9to5Google.)
  https://androidauthority.com/android-15-restricted-settings-sideloading-3481098
  https://9to5google.com/2024/09/12/android-15-sideloaded-apps-restrictions/

Emulator check (API 35): after `adb install`, `appops get <pkg> ACCESS_RESTRICTED_SETTINGS` reports "No
operations. Default mode: allow" and `packageSource=1` (other). So adb installs are exempt and the emulator cannot show
the restricted state; a GitHub-release APK opened from a file manager can.

Effect: DESIGN 11's card text stands. Phase 10 shows the "Allow restricted settings" steps when the listener toggle
cannot be enabled (`ACCESS_RESTRICTED_SETTINGS` not allowed, or access still off after the user returns).
