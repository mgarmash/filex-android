# filex-android

Native Android client for [filex](https://github.com/BRF-Tech/filex), the
self-hosted file manager. Kotlin + Jetpack Compose.

**Status: implementation of the v0.2 multi-server wave.** The plan, decisions
and task list are in [docs/PLAN.md](docs/PLAN.md).


## Build

Requirements: JDK 17 and an Android SDK with platform `android-37.0` and
build-tools. On the shared build machine `~/opt/android-env.sh` provides both;
`scripts/gradlew-locked` sources it automatically when `JAVA_HOME` is unset and
serializes Gradle runs.

```sh
scripts/gradlew-locked assembleDebug testDebugUnitTest test lintDebug
scripts/gradlew-locked licenseeDebug
```

A release APK is built with:

```sh
scripts/gradlew-locked :app:assembleRelease
```

It is unsigned unless `FILEX_KEYSTORE_FILE`, `FILEX_KEYSTORE_PASSWORD`,
`FILEX_KEY_ALIAS` and `FILEX_KEY_PASSWORD` are set. Pass
`-PfilexVersion=0.1.0` to set the release version name and derived version
code; local builds default to `0.0.0-dev`/1.

Tagged releases are built and signed by `.github/workflows/release.yml` using
GitHub secrets; signing material is never committed. User installation steps
are in [docs/INSTALL.md](docs/INSTALL.md), and the manual release-candidate
pass is in [docs/QA.md](docs/QA.md).

## MVP scope

- Offline pins - keep selected files and folders on the device.
- Two-way folder sync - the filex desktop sync model, on a phone.
- Share links - create, copy and revoke filex share links.
- Push notifications - filex events delivered to the phone.
- Multiple independent accounts/servers - account-scoped pins, sync, transfers,
  notifications and sign-out.

Explicitly out of scope for the MVP:

- Camera upload.
- End-to-end encrypted folders.
- iOS, web or desktop clients.
- Document editing, Office preview, wiki/sdoc features.

## Planning

The MVP is tracked as epic issues with task issues under them (label
`task`). The decomposition ([#7](https://github.com/mgarmash/filex-android/issues/7))
is in [docs/PLAN.md](docs/PLAN.md); each task has a spec in
[docs/tasks/](docs/tasks/).

| Epic | Area |
| --- | --- |
| [#1](https://github.com/mgarmash/filex-android/issues/1) | Foundation: auth, API client, browsing, transfers |
| [#2](https://github.com/mgarmash/filex-android/issues/2) | Offline pins |
| [#3](https://github.com/mgarmash/filex-android/issues/3) | Two-way sync engine |
| [#4](https://github.com/mgarmash/filex-android/issues/4) | Share links |
| [#5](https://github.com/mgarmash/filex-android/issues/5) | Push notifications |
| [#6](https://github.com/mgarmash/filex-android/issues/6) | Release readiness: CI, signing, QA, distribution |

## Documents

| File | Purpose |
| --- | --- |
| [docs/VISION.md](docs/VISION.md) | Product problem, users, principles, success criteria |
| [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) | Functional and non-functional requirements, acceptance scenarios, open questions |
| [docs/FILEX-API-NOTES.md](docs/FILEX-API-NOTES.md) | Verified facts about the filex HTTP API and its gaps |
| [docs/PLAN.md](docs/PLAN.md) | Decisions, task list, dependencies, waves, definition of done |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules and the contracts between them |
| [docs/TEST-MATRIX.md](docs/TEST-MATRIX.md) | Requirements and scenarios mapped to test levels |
| [docs/INSTALL.md](docs/INSTALL.md) | User installation, update, notification and uninstall guide |
| [docs/QA.md](docs/QA.md) | Manual release-candidate device QA checklist |
| [docs/adr/](docs/adr/) | Architecture decision records |
| [docs/tasks/](docs/tasks/) | Implementable task specs |
| [AGENTS.md](AGENTS.md) | Rules for planning and implementation agents |

## Related projects

- [BRF-Tech/filex](https://github.com/BRF-Tech/filex) - server, desktop app, CLI. MIT.
- [haiwen/seadroid](https://github.com/haiwen/seadroid) - Seafile Android client, UX reference only. AGPLv3; no code may be copied into this MIT repository.

## License

MIT. See [LICENSE](LICENSE).
