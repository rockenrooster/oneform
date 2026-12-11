# Release pipeline and updater

Ported from Trueform (same owner, same toolchain). Added on 2026-12-11 at the owner's request ("push and release so I
can start testing", "it's got a built-in updater right?"); this answers PLAN question 5 and reverses the v1 "no
`INTERNET` permission" decision (PLAN section 2, recorded in docs/PROGRESS.md).

## Where releases come from

`.github/workflows/release.yml` runs on every push to `main` (pushes that only touch `docs/` or Markdown files are
skipped) and when started by hand (`gh workflow run release.yml -R rockenrooster/oneform --ref main`). On an
`ubuntu-24.04` runner it:

1. installs platform 37.2 and build-tools 36;
2. runs the JVM unit tests;
3. builds the release APK (R8, shrunk resources) signed with the key in the repository's secrets, with
   `OF_BUILD_NUMBER` = the commit count and `OF_COMMIT` = the short hash;
4. publishes a GitHub release:
   - tag `build-<N>` (`N` = `git rev-list --count HEAD`), title `OneForm <version> build <N>`, marked latest;
   - `oneform.apk`, so https://github.com/rockenrooster/oneform/releases/latest/download/oneform.apk is always the
     newest build;
   - `oneform.apk.sha256` (sha256sum format) and `mapping.txt` (R8, for stack traces);
   - notes: version, build, commit, time, install steps, the signing certificate's SHA-256 and the commits since the
     previous `build-*` tag.

Without the signing secrets nothing is published: the APK stays with the run for seven days. An APK signed with
another key could not update an installed copy, so offering it would be a broken update.

Never rewrite the history of `main`: the build number is the commit count and must only grow.

## Signing

`scripts\release-key.ps1` (run once, on the development PC) creates `keys\oneform-release.keystore` (PKCS12, RSA 4096,
alias `oneform`, 10,000 days) with a random password. `keys\` is gitignored. The password is never shown or stored in
clear: it is kept encrypted with Windows DPAPI in `keys\oneform-release.password` (readable only by the same Windows
account; `scripts\release-key.ps1 -ShowPassword` prints it for a backup). The script sets the workflow's secrets
`OF_KEYSTORE_BASE64`, `OF_KEYSTORE_PASSWORD`, `OF_KEY_ALIAS` and `OF_KEY_PASSWORD` through `gh secret set` on
standard input, and starts a release build. `-SecretsOnly` sets the secrets again from the existing keystore. It
refuses to run when a keystore already exists.

**Back up the keystore and its password off the PC.** A build signed with any other key cannot update an installed
copy; the owner would have to uninstall (losing the layout unless exported first) to install it.

## Versions

- `versionCode` = the build number (`build-<N>`), so every release is an upgrade for Android's installer.
- `versionName` comes from `app/build.gradle.kts` (`0.9.0` after phase 09; each later phase raises it).
- Local builds have build number 0, and debug and staging builds use the application id
  `dev.oneform.launcher.debug`, so they install side by side with a release and never ask GitHub for updates.

## The in-app updater

`update/Updater.kt`.

- **Check**: once after the home screen's first frame and then at most every six hours when home is shown again;
  every time Settings opens (at most once a minute); Settings > System > Updates > "Check now" forces one. The
  switch "Check for updates" (on by default) stops all of them. One request at a time: `GET
  https://api.github.com/repos/rockenrooster/oneform/releases/latest`, 8 s timeouts, a generic User-Agent, nothing
  else sent. A tag `build-<N>` with `N` above this build is an update. Offline or any error: nothing is shown.
- **Shown**: a card at the top of Settings ("Update available", "Download and install"), and once per build a home
  snackbar "A OneForm update is available." with "Update", which opens Settings.
- **Download**: into the app's cache, with progress. Then the file must match `oneform.apk.sha256`, be the package
  `dev.oneform.launcher`, be signed with the installed app's certificate and have a higher version code; otherwise it
  is deleted and the card says why.
- **Install**: Android's `PackageInstaller`; Android shows its own confirmation. The first time, Android asks to allow
  "Install unknown apps" for OneForm. The layout, settings and widgets stay: it is an update, not a new install. The
  home screen restarts once the update is in.
