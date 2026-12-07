# AGENTS.md

Instructions for planning and implementation agents working in this repository.

## Read first

1. `docs/VISION.md` - product intent and scope.
2. `docs/REQUIREMENTS.md` - FR/NFR IDs and acceptance scenarios.
3. `docs/FILEX-API-NOTES.md` - verified API behaviour and gaps.
4. `README.md` - current phase.

## Current phase: planning

- Do not write application code until the MVP issues are decomposed and the
  decomposition is approved by the repository owner.
- Planning output is: a task list that maps every FR/NFR to implementable
  issues, with dependencies, acceptance checks and explicit non-goals.
- Keep this repository at vision/requirements level until then. No Gradle
  skeleton, no placeholder screens, no generated Android project.
- When decomposing, preserve requirement IDs. Do not invent scope; put new
  ideas under "Later" or an open question.

## Implementation rules

- Kotlin + Jetpack Compose; Gradle Kotlin DSL; JDK 17.
- Offline-first: Room is the UI's source; network fills it.
- WorkManager for background work; foreground service only for user-visible
  long transfers.
- The sync engine is pure Kotlin, deterministic and unit-tested on the JVM.
- Follow `filex sync` conflict rules; a failed sync must never delete data.
- No code copied from Seadroid or any AGPL source. MIT-compatible dependencies
  only; record new dependencies and their licenses.
- Tokens in Keystore-backed storage; never in logs, fixtures, screenshots or
  diagnostics.
- Pin the filex server/OpenAPI version; unknown fields are ignored.
- English for code, comments and documentation; English and Russian UI strings.

## Security and safety

- Never commit tokens, keystores, signing passwords or `local.properties`.
- Never run destructive tests against the production `f.mgr.sh` tree. Use a
  disposable test storage or a local filex instance.
- Do not weaken TLS verification to make a self-signed server work; document a
  proper trust path instead.

## Verification

- Every change: build + unit tests + lint.
- Sync engine changes: unit tests for first run, conflict, delete, edit-beats-
  delete and interrupted transfer.
- API changes: integration test against the pinned filex release.
- UI changes: verify on a real device or emulator, including process death and
  Doze where relevant.

## Pull requests

- One concern per PR; reference the requirement and issue it implements.
- Describe what was verified and what was not.
- Update `docs/REQUIREMENTS.md` or `docs/VISION.md` when behaviour or scope
  changes; do not leave docs stale.
