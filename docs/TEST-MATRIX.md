# Test matrix

Levels: **U** = JVM unit test (`./gradlew test` / `testDebugUnitTest`,
includes Robolectric), **I** = integration test against a disposable filex
v0.62.1 (`./gradlew integrationTest`, T-19), **D** = device/emulator check
recorded in `docs/QA.md` (T-18).

## Scenarios

| ID | Scenario | U | I | D |
| --- | --- | --- | --- | --- |
| A-1 | Pin empty local vs populated server; survive kill | T-06 E-1, E-1k | T-19 sync A-1 | T-11, QA |
| A-2 | Same file edited on both sides | T-03 rules, T-06 E-2, E-2s, E-11, E-12, E-13 | T-19 A-2 | T-11, QA |
| A-3 | Delete one side, other untouched | T-03, T-06 E-3, E-3f | T-19 A-3 | T-11, QA |
| A-4 | Delete one side, edit other | T-03, T-06 E-4 | T-19 A-4 | T-11, QA |
| A-5 | Kill mid-upload, resume staged | T-05 staged resume, T-06 E-5, T-09 worker | T-19 A-5 | T-09, QA |
| A-6 | Create, copy, revoke share link | T-05, T-12 | T-19 share → 410 | T-12, QA |
| A-7 | Notification with app killed, deep link | T-13 repo/router/worker, T-14 state machine | – | T-13 (polling), T-14 (instant), QA |
| A-8 | Invalid/revoked token | T-02 401 mapping, T-07 state machine | T-19 401 with bad token | T-07, QA |
| A-9 | Server offline during sync | T-06 E-7 | T-19 container stop | QA |
| A-10 | Pinned folder renamed on server | T-06 E-8 | T-19 A-10 | T-11, QA |

## Functional requirements

| ID | U | I | D |
| --- | --- | --- | --- |
| FR-1 | T-02 (auth endpoints, PKCE vector), T-04 TokenStore, T-07 | T-19 hand-off | T-07 browser sign-in, TLS error |
| FR-2 | T-02 list mapping, T-08 repo + Compose | T-19 list | T-08 5 000-entry folder, offline banner |
| FR-3 | T-02 download, T-05 uploads, T-09 worker | T-19 staged, Range | T-09 kill/resume, share-in, save-as |
| FR-4 | T-04 DAOs, T-11 PinRepository availability | – | T-11 airplane mode, T-16 SAF |
| FR-5 | T-03, T-06, T-10 | T-19 sync suite | T-11 |
| FR-6 | T-05, T-12 | T-19 | T-12 |
| FR-7 | T-13, T-14 | – | T-13, T-14 |
| FR-8 | T-15 Redactor/report, T-11 status | – | T-15 export check |

## Multi-server requirements

| ID | U | I | D |
| --- | --- | --- | --- |
| MS-1 | T-20/T-21 scoped credentials and duplicate-account tests, T-25 account switching | T-27 two-server independent connection/401 isolation | QA rows 23–25 |
| MS-2 | T-20 schema v3 and migration tests, T-22 storage ownership, T-24 provider ids | T-27 generated v0.1 fixture migration, identical-path isolation, second-server ADR-0004 matrix | QA rows 21–23 |
| MS-3 | T-22/T-23 worker and notification ownership tests, T-25 selective sign-out tests | T-27 concurrent work, offline server and selective sign-out | QA rows 24–26 |
| MS-4 | T-25 share-target/account-selection tests | – | Manual share-in with two accounts |
| MS-5 | T-25/T-26 navigation and aggregate-screen tests | – | Manual switching/rotation checks |
| MS-6 | T-23 UnifiedPush instance routing tests, T-24 DocumentsProvider id tests | – | QA row 27 |

## Non-functional requirements

| ID | Check |
| --- | --- |
| NFR-1 | T-01 build config review; `aapt2 dump badging` minSdk 26 |
| NFR-2 | Review: UI observes Room (T-08), WorkManager only (T-09/T-11/T-13) |
| NFR-3 | T-02 log redaction test, T-04 TokenStore, T-15 Redactor; manual: no token in `adb logcat` during sign-in |
| NFR-4 | T-06 E-1k/E-5/E-6/E-10, T-09 resume, atomic install review, T-27 migration restart/offline-no-delete coverage |
| NFR-5 | T-05 streaming test, T-08 mapping benchmark, T-10 20 000-row baseline; device: 20 000-file pin |
| NFR-6 | CI runs `lint`, unit tests, build on every PR (T-01); integration workflow (T-19) extended to two disposable servers (T-27) |
| NFR-7 | `licensee` task in CI (T-01); `docs/DEPENDENCIES.md` |
| NFR-8 | T-17 lint + fontScale tests; manual TalkBack |
| NFR-9 | T-02 unknown-field tests; T-19 and T-27 against disposable v0.62.1 servers; About shows server release (T-15) |
| NFR-10 | T-01 debug artifact; T-18 signed release; T-27 upgrade/QA documentation |
