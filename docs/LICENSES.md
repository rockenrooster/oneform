# Third-party software in OneForm

OneForm is licensed under the Apache License 2.0 (`LICENSE`). The release APK contains these libraries, all under
the Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0):

| Library | Used for |
|---|---|
| Kotlin standard library (JetBrains) | The language runtime |
| kotlinx.coroutines (JetBrains) | Settings screens and the updater's background work |
| AndroidX Core | Compatibility helpers |
| AndroidX RecyclerView | The app drawer's grid |
| AndroidX DynamicAnimation | Spring motion (drawer, pages, drops) |
| AndroidX ProfileInstaller | Installing the baseline profile after the unlock |
| AndroidX Activity (Compose) | Settings, onboarding, the Edit sheet, import |
| Jetpack Compose UI, Foundation, Material 3 (and their AndroidX dependencies, including `androidx.graphics:graphics-path`, which adds the small native library `libandroidx.graphics.path.so`) | Settings, onboarding, the Edit sheet, import |

Test-only libraries (JUnit 4, org.json, AndroidX Test, UiAutomator) are not in the APK. The app's Settings > System >
Licences shows the same list in short.
