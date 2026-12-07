# Dependencies

Direct dependencies and Gradle plugins declared by this repository. Versions
live only in `gradle/libs.versions.toml`; the module column says where the
dependency is used now, or which later task is expected to add the usage.

| Name | Version | License | Module | Why |
| --- | --- | --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 | build plugins | Android application/library builds |
| Kotlin Gradle Plugin | 2.4.21 | Apache-2.0 | build plugins, `:core:*` | Kotlin/JVM compilation; AGP built-in Kotlin alignment |
| Kotlin Compose compiler plugin | 2.4.21 | Apache-2.0 | `:app` | Compile Jetpack Compose UI |
| Kotlin serialization compiler plugin | 2.4.21 | Apache-2.0 | `:core:api`; catalog for T-07 | Serializable DTOs and type-safe routes |
| KSP | 2.3.14 | Apache-2.0 | `:core:data` build | Room annotation processing |
| Licensee Gradle Plugin | 1.14.1 | Apache-2.0 | `:app` build | Fail builds on non-MIT-compatible shipped licenses and emit notices JSON |
| Compose BOM | 2026.09.00 | Apache-2.0 | `:app` | Compatible Compose versions without repeating versions |
| Compose UI / Foundation | BOM-managed (1.12.1) | Apache-2.0 | `:app` | Compose UI primitives and layout |
| Compose Material 3 | BOM-managed (1.4.0) | Apache-2.0 | `:app` | Material 3 theme and components |
| Activity Compose | 1.13.0 | Apache-2.0 | `:app` | `ComponentActivity`, `setContent`, edge-to-edge |
| Lifecycle Runtime Compose | 2.11.1 | Apache-2.0 | catalog only, T-07/T-08 | Lifecycle-aware Compose state |
| Navigation Compose | 2.10.2 | Apache-2.0 | catalog only, T-07 | Type-safe navigation |
| Room runtime/ktx/compiler | 2.8.5 | Apache-2.0 | `:core:data` | Offline-first database and exported schemas |
| WorkManager runtime/testing | 2.12.0 | Apache-2.0 | catalog only, T-09/T-11/T-13 | Reliable background transfers, sync and polling |
| DataStore Preferences | 1.3.0 | Apache-2.0 | `:core:data` | Settings, pending-auth and encrypted-token storage |
| OkHttp | 5.5.1 | Apache-2.0 | `:core:api` | HTTP client |
| MockWebServer | 5.5.1 | Apache-2.0 | `:core:api` tests | HTTP API unit tests |
| kotlinx.serialization JSON | 1.13.0 | Apache-2.0 | `:core:api`, `:core:data` | JSON DTO parsing and persistence with forward compatibility |
| kotlinx.coroutines core/android/test | 1.11.0 | Apache-2.0 | `:core:api` (core/test), `:core:sync`, `:core:data` (core/test); catalog for later Android tasks/tests | Coroutines, Android integration and tests |
| Coil Compose / OkHttp networking | 3.6.3 | Apache-2.0 | catalog only, T-08 | Image thumbnails with a separate cache |
| AndroidX Browser | 1.10.0 | Apache-2.0 | catalog only, T-07 | Custom Tab browser sign-in |
| Robolectric | 4.18.1 | MIT | `:core:data` tests, catalog Android tests | JVM tests for Android framework-facing code |
| Turbine | 1.2.1 | Apache-2.0 | `:core:data` tests, catalog tests | Flow assertions |
| JUnit 4 | 4.13.2 | EPL-1.0 | `:core:model`, `:core:sync`, `:core:api`, `:core:data` tests | JVM test runner; test-only, not shipped in the app |

Licensee intentionally does not allow EPL-1.0 because it validates the shipped
application dependency graph; JUnit 4 is used only in test classpaths. No
`allowUrl(...)` exception is configured: no current shipped dependency requires
the Android Software Development Kit License URL.
