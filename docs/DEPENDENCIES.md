# Dependencies

Direct dependencies and Gradle plugins declared by this repository. Versions
live only in `gradle/libs.versions.toml`; the module column says where the
dependency is used now, or which later task is expected to add the usage.

| Name | Version | License | Module | Why |
| --- | --- | --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 | build plugins | Android application/library builds |
| Kotlin Gradle Plugin | 2.4.21 | Apache-2.0 | build plugins, `:core:*` | Kotlin/JVM compilation; AGP built-in Kotlin alignment |
| Kotlin Compose compiler plugin | 2.4.21 | Apache-2.0 | `:app` | Compile Jetpack Compose UI |
| Kotlin serialization compiler plugin | 2.4.21 | Apache-2.0 | `:core:api`, `:app` | Serializable DTOs and type-safe routes |
| KSP | 2.3.14 | Apache-2.0 | `:core:data` build | Room annotation processing |
| Licensee Gradle Plugin | 1.14.1 | Apache-2.0 | `:app` build | Fail builds on non-MIT-compatible shipped licenses and emit notices JSON |
| Compose BOM | 2026.09.00 | Apache-2.0 | `:app` | Compatible Compose versions without repeating versions |
| Compose UI / Foundation | BOM-managed (1.12.1) | Apache-2.0 | `:app` | Compose UI primitives and layout |
| Compose Material 3 | BOM-managed (1.4.0) | Apache-2.0 | `:app` | Material 3 theme and components |
| Compose Material Icons Extended | BOM-managed (1.7.8) | Apache-2.0 | `:app` | Bottom-navigation and form icons |
| Activity Compose | 1.13.0 | Apache-2.0 | `:app` | `ComponentActivity`/`AppCompatActivity` base, `setContent`, edge-to-edge |
| AndroidX AppCompat | 1.7.1 | Apache-2.0 | `:app` | Backward-compatible per-app language storage and application for the in-app language picker |
| Lifecycle Runtime/ViewModel Compose + Lifecycle Process | 2.11.1 | Apache-2.0 | `:app` | Lifecycle-aware Compose state, manually-created ViewModels and foreground detection for notification polling |
| Navigation Compose | 2.10.2 | Apache-2.0 | `:app` | Type-safe navigation |
| Room runtime/ktx/compiler | 2.8.5 | Apache-2.0 | `:core:data`, `:app` | Offline-first database and exported schemas |
| WorkManager runtime/testing | 2.12.0 | Apache-2.0 | `:app` (testing is test-only) | Reliable background transfers, sync and polling; sign-out cancellation |
| DataStore Preferences | 1.3.0 | Apache-2.0 | `:core:data` | Settings, pending-auth and encrypted-token storage |
| OkHttp | 5.5.1 | Apache-2.0 | `:core:api`, `:app`; `:core:data` tests | HTTP client and app-owned shared client |
| MockWebServer | 5.5.1 | Apache-2.0 | `:core:api`, `:core:data`, `:app` tests | HTTP API, account-state, sync adapter and transfer worker unit tests |
| kotlinx.serialization JSON | 1.13.0 | Apache-2.0 | `:core:api`, `:core:data`, `:app` | JSON DTO parsing, persistence with forward compatibility and type-safe routes |
| kotlinx.coroutines core/android/test | 1.11.0 | Apache-2.0 | `:core:api` (core/test), `:core:sync`, `:core:data` (core/test), `:app` (android/test) | Coroutines, Android integration and tests |
| Media3 ExoPlayer, OkHttp data source and UI | 1.11.1 | Apache-2.0 | `:app` | Lifecycle-managed in-app audio/video playback, authenticated range streaming and standard video controls |
| Coil Compose / OkHttp networking / SVG decoder | 3.6.3 | Apache-2.0 | `:app` | Image thumbnails with a separate authenticated loader and 200 MiB disk cache, and local image preview rendering including SVG |
| Multiplatform Markdown Renderer Android/M3 | 0.39.2 | Apache-2.0 | `:app` | Compose-native rendered Markdown preview; wraps the actively maintained JetBrains Markdown parser and avoids a fragile in-app half-parser |
| AndroidX Browser | 1.10.0 | Apache-2.0 | `:app` | Custom Tab browser sign-in |
| UnifiedPush connector | 3.3.6 | Apache-2.0 | `:app` | Distributor registration and decrypted Web Push wake-up messages for instant notifications |
| Tink Android | 1.24.0 | Apache-2.0 | `:app` (substituted transitive dependency of the UnifiedPush connector) | Android-correct Web Push decryption implementation; replaces the connector’s JVM `tink` artifact as upstream recommends |
| Robolectric | 4.18.1 | MIT | `:core:data`, `:app` tests | JVM tests for Android framework-facing code |
| Compose UI test JUnit4/manifest | BOM-managed (1.12.1) | Apache-2.0 | `:app` tests | Robolectric Compose UI tests |
| Turbine | 1.2.1 | Apache-2.0 | `:core:data` tests, catalog tests | Flow assertions |
| JUnit 4 | 4.13.2 | EPL-1.0 | `:core:model`, `:core:sync`, `:core:api`, `:core:data`, `:app` tests | JVM test runner; test-only, not shipped in the app |

Licensee intentionally does not allow EPL-1.0 because it validates the shipped
application dependency graph; JUnit 4 is used only in test classpaths. No
`allowUrl(...)` exception is configured: no current shipped dependency requires
the Android Software Development Kit License URL.

The Markdown renderer was chosen deliberately over a small hand-written parser: stable release
0.39.2 is older than the repository dependency-age minimum, is Apache-2.0, and the upstream
project is actively maintained. Versions 0.40 and newer are compiled for Java 21, while this
repository builds and runs JVM tests on JDK 17; 0.39.2 is the newest stable line still compiled
for Java 17. The release candidate line is intentionally not used.

## Bundled artwork

`assets/ic_launcher.svg` and the generated launcher vector layers are adapted
from `packages/core/src/components/LogoMark.vue` in BRF-Tech/filex v0.62.1
(commit `33da87c1523a42ffe22a605f7b4a57e4693e9834`). The upstream repository is
MIT-licensed (`LICENSE`, copyright (c) 2026 BRF Tech); the Android adaptation
uses a deeper blue background and an Android-green check accent so it is
distinguishable from the filex web app icon.
