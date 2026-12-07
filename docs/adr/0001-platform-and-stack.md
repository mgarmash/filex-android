# ADR-0001: Platform, identity and technology stack

Status: accepted (2026-12-07). Resolves REQUIREMENTS open questions 1, 2, 3, 8.

## Decision

| Item | Decision |
| --- | --- |
| Application id | `io.github.mgarmash.filex` (release), `io.github.mgarmash.filex.debug` (debug, `applicationIdSuffix = ".debug"`) so both builds can be installed side by side |
| App name | `filex` (debug: `filex debug`) |
| Kotlin package root | `io.github.mgarmash.filex` |
| minSdk | 26 (Android 8.0). No blocker found: everything used below exists on 26 (`java.nio.file` incl. `Files.move(ATOMIC_MOVE)`, notification channels, `JobScheduler`-backed WorkManager). |
| compileSdk / targetSdk | 37 (newest stable platform in `sdkmanager --list` on 2026-12-07; 38 is beta). If the pinned AGP cannot compile against 37, use 36 and record it in `gradle/libs.versions.toml`. |
| Toolchain | JDK 17 (Gradle `jvmToolchain(17)`), Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml`, Gradle wrapper committed. |
| Accounts | One server, one account per install (VISION principle 7). Multi-account is Later. |
| Distribution | Sideload. Signed release APK attached to a GitHub Release (ADR-0007). Play Store is a later decision. |

## Stack

All dependencies must be Apache-2.0/MIT/BSD (MIT-compatible). New dependencies
are recorded in `docs/DEPENDENCIES.md` with their license.

| Concern | Choice | Why |
| --- | --- | --- |
| UI | Jetpack Compose + Material 3 (Compose BOM), Navigation Compose with type-safe `@Serializable` routes | NFR-2, no Fragments |
| DI | Manual: one `AppContainer` created in `FilexApp.onCreate()` | Fewer moving parts than Hilt/kapt; the graph is small |
| Async | kotlinx.coroutines + Flow | |
| HTTP | OkHttp 5 | NFR-2 |
| JSON | kotlinx.serialization (`ignoreUnknownKeys = true`, `explicitNulls = false`, `coerceInputValues = true`) | NFR-2, NFR-9; the single recorded choice |
| DB | Room (KSP) with exported schemas | NFR-2 |
| Settings | Jetpack DataStore (Preferences) | |
| Background | WorkManager (`CoroutineWorker`, `setForeground` with `dataSync` type for long runs) | NFR-2 |
| Images | Coil 3 (`coil-compose`, `coil-network-okhttp`) with its own disk cache | NFR-5: thumbnails cached and evicted separately from pins |
| Custom tabs | `androidx.browser` | browser sign-in (ADR-0002) |
| Push | UnifiedPush Android connector (Apache-2.0), optional at runtime | ADR-0005 |
| Tests | JUnit 4, kotlinx-coroutines-test, OkHttp MockWebServer, Turbine, Robolectric (Room/DataStore/Workers on the JVM), `androidx.work:work-testing` | NFR-6 |
| License report | `app.cash.licensee` Gradle plugin: fails the build on a non-allowed license and produces the in-app notices JSON | NFR-7 |

Not used: Google Play Services, Firebase, RxJava, Fragments, Hilt/Dagger,
`androidx.security:security-crypto` (deprecated; ADR-0002 uses the Keystore
directly).

## Module layout

```
:app            Android application: Compose UI, navigation, AppContainer, workers,
                FileProvider, DocumentsProvider, notifications, deep links
:core:model     Pure Kotlin (JVM): RemotePath, FileEntry, Signature, ids, Result types
:core:api       Pure Kotlin (JVM): FilexClient over OkHttp + kotlinx.serialization,
                DTOs, staged uploads, downloads, shares, notifications, auth hand-off
:core:sync      Pure Kotlin (JVM): planner (port of filex filesync/plan.go), engine,
                ledger, JvmLocalFs (java.nio), RemoteFs/StateStore interfaces, fakes
:core:data      Android library: Room database + DAOs, repositories, TokenStore
                (Keystore), settings DataStore, Room-backed sync StateStore
```

Dependency direction: `app -> data -> {api, sync} -> model`. `:core:sync`
never depends on `:core:api`; it talks to the server only through its
`RemoteFs` interface, which `:core:data` implements over `FilexClient`. This
keeps the engine deterministic and fully testable with in-memory fakes
(AGENTS.md: "The sync engine is pure Kotlin, deterministic and unit-tested on
the JVM").

## Consequences

- `:core:model`, `:core:api`, `:core:sync` run their tests with plain
  `./gradlew :core:sync:test` (no Android, fast).
- Android-specific code is concentrated in `:core:data` and `:app`.
