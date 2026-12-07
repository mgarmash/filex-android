# MVP implementation plan

The decomposition requested in #7. Inputs: VISION.md, REQUIREMENTS.md,
FILEX-API-NOTES.md, the epics #1–#6. Everything here was checked against the
filex source at tag v0.62.1 (the release f.mgr.sh runs) and a live local
v0.62.1 container on 2026-12-07.

## Decisions (open questions of REQUIREMENTS.md)

| # | Question | Decision | Record |
| --- | --- | --- | --- |
| 1 | App id, name, packages | `io.github.mgarmash.filex` (+`.debug`), "filex", 5 Gradle modules | ADR-0001 |
| 2 | minSdk / target | minSdk 26, compile/target 37 | ADR-0001 |
| 3 | Single account/server | Confirmed for the MVP | ADR-0001 |
| 4 | Push transport | Bell polling (always) + optional UnifiedPush as a Web Push endpoint; no FCM | ADR-0005 |
| 5 | Server baseline | filex v0.62.1, Docker `slim-v0.62.1`, OpenAPI vendored | ADR-0006 |
| 6 | What can be pinned | Any folder or file in any storage, storage roots included | ADR-0003 |
| 7 | Desktop vocabulary | Conflict copy names byte-identical to filex; badges ✓ ◐ ⟳ ☁ as icons; own status words in EN/RU | ADR-0003, ADR-0004 |
| 8 | Distribution | Sideload from GitHub Releases, signed APK; Play later | ADR-0007 |
| – | Auth method | Browser hand-off (filex desktop PKCE flow) + paste token; session only for push registration | ADR-0002 |
| – | Sync algorithm | Rule-for-rule port of filex `filesync` (MIT) | ADR-0004 |

Contracts between modules: docs/ARCHITECTURE.md. Test levels: docs/TEST-MATRIX.md.

## Tasks

Each task has a full spec in `docs/tasks/` and a GitHub issue (label `task`,
milestone MVP v0.1): **task T-NN is issue #(NN+7)**, i.e. T-01 = #8 … T-19 = #26. "Parallel" means no shared files beyond the version
catalog and `docs/DEPENDENCIES.md`.

| Task | Title | Epic | Requirements | Depends on |
| --- | --- | --- | --- | --- |
| T-01 | Scaffold, build, CI | #6 | NFR-1,2,6,7,8,10 | – |
| T-02 | API client core (model, auth, browse, download) | #1 | FR-1,2,3; NFR-3,9 | T-01 |
| T-03 | Sync planner | #3 | FR-5; NFR-4,6 | T-01 |
| T-04 | Data layer (Room, TokenStore, settings) | #1 | FR-1,4; NFR-2,3,4 | T-01 |
| T-05 | API: uploads, shares, notifications | #1 #4 #5 | FR-3,6,7; NFR-4,5 | T-02 |
| T-06 | Sync engine + ledger + JvmLocalFs | #3 | FR-5; NFR-4,6 | T-03 |
| T-07 | App shell, onboarding, sign-in/out | #1 | FR-1,8; NFR-3,8 | T-02, T-04 |
| T-08 | Browsing | #1 | FR-2; NFR-2,5 | T-07 |
| T-09 | Transfers, open, save, upload, share-in | #1 | FR-3,4; NFR-4,5 | T-05, T-08 |
| T-10 | Sync adapters (ApiRemoteFs, Room store) | #3 | FR-5; NFR-4,5 | T-04, T-05, T-06 |
| T-11 | Pins, sync workers, sync UI | #2 #3 | FR-4,5,8 | T-08, T-09, T-10 |
| T-12 | Share links | #4 | FR-6 | T-05, T-08 |
| T-13 | Notifications (polling, deep links) | #5 | FR-7,8 | T-05, T-08 |
| T-14 | UnifiedPush instant notifications | #5 | FR-7 | T-13 |
| T-15 | Settings, diagnostics, licenses | #6 | FR-8; NFR-3,7,9 | T-07 |
| T-16 | DocumentsProvider for pins | #2 | FR-4 | T-11 |
| T-17 | Localization and accessibility pass | #6 | NFR-8 | UI tasks |
| T-18 | Release pipeline, INSTALL, QA checklist | #6 | NFR-6,7,10 | T-01 (docs last) |
| T-19 | Integration tests vs filex v0.62.1 | #6 | NFR-6,9 | T-05, T-06, T-10 (script after T-01) |

```mermaid
flowchart LR
  T01 --> T02 & T03 & T04
  T02 --> T05 & T07
  T04 --> T07 & T10
  T03 --> T06
  T05 --> T09 & T10 & T12 & T13
  T06 --> T10
  T07 --> T08 & T15
  T08 --> T09 & T12 & T13
  T09 --> T11
  T10 --> T11 & T19
  T11 --> T16
  T13 --> T14
  T11 & T12 & T13 & T14 & T15 & T16 --> T17
  T01 --> T18
  T17 --> REL[v0.1.0 release]
  T18 --> REL
  T19 --> REL
```

### Waves (at most 3 implementation agents at once; one Gradle build at a time on the build machine)

| Wave | Tasks in parallel |
| --- | --- |
| 1 | T-01 |
| 2 | T-02, T-03, T-04 |
| 3 | T-05, T-06, T-07 |
| 4 | T-08, T-10, T-19 (script + API contract part) |
| 5 | T-09, T-12, T-15 |
| 6 | T-11, T-13 |
| 7 | T-14, T-16, T-19 (sync e2e part) |
| 8 | T-17, T-18 → release v0.1.0 |

## Requirement traceability

| ID | Tasks |
| --- | --- |
| FR-1 Server and authentication | T-02, T-04, T-07 |
| FR-2 Browsing | T-02, T-08 |
| FR-3 Transfers | T-02, T-05, T-09 |
| FR-4 Offline pins | T-04, T-09 (view cache), T-11, T-16 |
| FR-5 Two-way sync | T-03, T-06, T-10, T-11, T-19 |
| FR-6 Share links | T-05, T-12 |
| FR-7 Push notifications | T-05, T-13, T-14 |
| FR-8 Settings and diagnostics | T-07, T-11, T-13, T-15 |
| NFR-1 Platform | T-01 |
| NFR-2 Architecture | T-01, T-04, T-08 |
| NFR-3 Security | T-02, T-04, T-07, T-15 |
| NFR-4 Reliability | T-04, T-05, T-06, T-09, T-10 |
| NFR-5 Performance | T-05, T-08, T-09, T-10 |
| NFR-6 Testing | T-01, T-03, T-06, T-19, T-18 |
| NFR-7 Licensing | T-01, T-15 |
| NFR-8 Localization/a11y | T-01, T-07, T-17 |
| NFR-9 API compatibility | T-02, T-15, T-19, ADR-0006 |
| NFR-10 Distribution | T-01, T-18 |

## Definition of done (every task)

1. The spec's scope is implemented; anything not done is listed in the PR as
   "not done" with a reason (never silently dropped).
2. `scripts/gradlew-locked` with the spec's commands is green locally, and CI
   is green on the PR.
3. Tests named in the spec exist and pass.
4. New dependencies are in the version catalog and `docs/DEPENDENCIES.md`.
5. Docs changed with behaviour (ARCHITECTURE.md contracts, ADRs, README).
6. The PR says what was verified (commands, device/emulator checks) and what
   was not.

## Later (not in the MVP; recorded so nothing is lost)

- Rename/move/copy of server items; search; trash and version history UI.
- Editing unpinned files with upload-back.
- On-demand download through the DocumentsProvider for non-pinned files.
- Live updates over the filex WebSocket while the app is open.
- "Discard" for held items (port `discard.go`).
- Multi-account / multi-server; tenant realms.
- Camera upload, E2E folders, Office editing (VISION out-of-scope list).
- Play Store listing; reproducible builds; F-Droid.
