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

## How work is tracked (since 2026-12-11)

Tasks, specs and statuses live in the GitHub project
[**filex-android**](https://github.com/users/mgarmash/projects/3) as issues
with acceptance criteria — not in this repository. The historical task
decomposition (T-01…T-27) shipped in v0.1.0/v0.2.0 and is preserved in git
history; the task-spec files under `docs/tasks/` were removed when tracking
moved to the project.

Process rules:

- Before tagging a release, the version's CHANGELOG.md section must be
  written in the same or a preceding commit — the release workflow refuses
  to publish without it.
- Ideas that are not yet tasks become issues titled `Idea: …` in the
  project, status Todo.
