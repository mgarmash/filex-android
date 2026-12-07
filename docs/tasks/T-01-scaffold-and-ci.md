# T-01 Project scaffold, build and CI

Epic: #6 (release readiness), enables all others. Requirements: NFR-1, NFR-2,
NFR-6 (CI), NFR-7, NFR-8 (string resources), NFR-10 (debug APK).
Depends on: nothing. Blocks: every other task.

## Goal

A clean checkout builds a debug APK with `./gradlew assembleDebug`, runs unit
tests and lint, and CI does the same on every PR. No features yet.

## Scope

1. Gradle wrapper (latest stable Gradle supported by the chosen AGP),
   `settings.gradle.kts` with modules `:app`, `:core:model`, `:core:api`,
   `:core:sync`, `:core:data` (ADR-0001), `gradle/libs.versions.toml` holding
   **every** version. Pick the newest *stable* versions that were published at
   least 7 days ago (check Maven metadata dates): AGP (9.5.x line at time of
   writing; not alpha/beta/rc), Kotlin + Compose compiler plugin (2.5.x),
   KSP matching Kotlin, Compose BOM, Material 3, Activity Compose, Lifecycle,
   Navigation Compose, Room, WorkManager, DataStore, OkHttp (5.x) +
   MockWebServer, kotlinx.serialization, kotlinx.coroutines, Coil 3,
   androidx.browser, Robolectric, Turbine, JUnit 4, `app.cash.licensee`.
   Only declare what modules use now; later tasks add usages, not versions,
   unless they need a new library (then they add it to the catalog and to
   `docs/DEPENDENCIES.md`).
2. Convention: no `buildSrc`; keep per-module `build.gradle.kts` short.
   `jvmToolchain(17)` everywhere. `:core:model`, `:core:api`, `:core:sync` are
   `org.jetbrains.kotlin.jvm` modules; `:core:data` is an Android library;
   `:app` is the application.
3. `:app`: `applicationId = "io.github.mgarmash.filex"`, debug suffix
   `.debug`, `minSdk 26`, `compileSdk`/`targetSdk` 37 (fallback 36 if the
   AGP cannot; write the reason in the catalog as a comment). Release:
   `isMinifyEnabled = true`, `isShrinkResources = true`,
   `proguard-rules.pro` with keep rules for kotlinx.serialization and OkHttp.
   Signing per ADR-0007 (env vars; unsigned when absent). `versionName` /
   `versionCode` from `-PfilexVersion=0.1.0` (default `0.0.0-dev` / 1).
   `MainActivity` with a Material 3 Compose theme (dynamic color on 31+,
   light/dark) showing the app name and version only. `FilexApp`
   Application class with an empty `AppContainer`.
   Manifest: `allowBackup=false`, `fullBackupContent=false`,
   `dataExtractionRules` excluding everything, `networkSecurityConfig`
   (ADR-0002: system + user anchors; cleartext only for localhost/127.0.0.1/
   10.0.2.2 and only in `src/debug/res/xml`), `INTERNET`,
   `ACCESS_NETWORK_STATE` permissions.
4. Strings: `app/src/main/res/values/strings.xml` and `values-ru/strings.xml`
   with `app_name`. Android lint `MissingTranslation` as error.
5. Lint: `lint { abortOnError = true; warningsAsErrors = false; checkDependencies = true }`,
   a `lint-baseline.xml` only if unavoidable.
6. `licensee` configured with `allow("Apache-2.0")`, `allow("MIT")`,
   `allow("BSD-2-Clause")`, `allow("BSD-3-Clause")`, `allowUrl(...)` for the
   AndroidX/Google "Android Software Development Kit License" only if a
   dependency requires it (record why). `docs/DEPENDENCIES.md`: table
   name · version · license · module · why.
7. `scripts/gradlew-locked` (bash, `set -euo pipefail`): if `JAVA_HOME` unset
   and `~/opt/android-env.sh` exists, source it; then
   `exec flock /tmp/filex-android-gradle.lock ./gradlew "$@"` (from the repo
   root, resolving its own dir). Agents on the shared build machine must use
   it (only one Gradle build at a time; the machine has ~3 GB free RAM).
   Repo `gradle.properties`: `org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8`,
   `android.useAndroidX=true`, `kotlin.code.style=official`,
   `android.nonTransitiveRClass=true`.
8. `.gitignore`: Android/Gradle defaults plus `local.properties`, `*.jks`,
   `*.keystore`, `/.kotlin`, `/build`, `**/build`, `.idea/`.
9. CI `.github/workflows/ci.yml` on `pull_request` and `push` to `main`:
   ubuntu-latest, `actions/setup-java` (temurin 17),
   `gradle/actions/setup-gradle`, then
   `./gradlew --stacktrace lintDebug testDebugUnitTest test assembleDebug licenseeDebug`
   (use the actual task names that exist), upload `app/build/outputs/apk/debug/*.apk`
   as artifact `app-debug`, upload test reports on failure. Concurrency group
   per ref with cancel-in-progress. No secrets used.
10. Placeholder tests so each module's test task runs: one trivial JVM test in
    `:core:model` (e.g. a constant) is enough; real tests come with features.
11. Update `README.md` "Status" (implementation in progress, link
    `docs/PLAN.md`) and add a "Build" section: requirements (JDK 17, Android
    SDK 37), commands.

## Acceptance

- `scripts/gradlew-locked assembleDebug testDebugUnitTest test lintDebug`
  passes locally on the build machine.
- CI is green on the PR and the `app-debug` artifact installs (`aapt2 dump badging`
  shows the package `io.github.mgarmash.filex.debug`, minSdk 26).
- `./gradlew :app:assembleRelease` without signing env vars produces an
  unsigned, minified APK.
- No version literal outside `libs.versions.toml` (except the Gradle wrapper).

## Out of scope

Any feature code, DI graph content, screens beyond the version text.
