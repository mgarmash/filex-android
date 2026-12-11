# AGENTS.md

Instructions for implementation agents working in this repository.

## Read first

1. Your GitHub issue — fetch it with `gh issue view <n> -R mgarmash/filex-android`.
   It is your scope and acceptance criteria (binding). Work is tracked in the
   GitHub project "filex-android", not in repository documents.
2. `docs/ARCHITECTURE.md` - binding module contracts (names, signatures, schema).
3. The ADRs in `docs/adr/` relevant to your change.
4. `docs/FILEX-API-NOTES.md` - verified wire formats of filex v0.62.1.
5. `docs/REQUIREMENTS.md`, `docs/VISION.md` - product intent and IDs.

## Current phase: rolling product development

Implement exactly your issue's scope. If the issue is wrong or incomplete, do
the closest correct thing, and say so in the PR under "Deviations"; do not
invent features (file a new `Idea:` issue instead).

## Workflow for one task

1. Work in your own git worktree/branch `<fix|feat>-<short-slug>` from the
   latest `origin/main`. Never commit to `main` directly.
2. Build with `scripts/gradlew-locked <tasks>` (in scripts/), never with
   bare `./gradlew` on the shared build machine: it serialises Gradle builds
   (the machine has ~3 GB of free RAM). It sources `~/opt/android-env.sh`
   (JDK 17, Android SDK in `~/opt/android-sdk`) when `JAVA_HOME` is unset.
   Run the narrowest tasks that cover your change while iterating, and the issue's acceptance commands before opening the PR.
3. Commit in small logical steps with clear messages.
4. Push the branch and open a PR with `gh pr create` against `main`:
   body with `Closes #<issue>`, "What was verified" (exact commands +
   results), "Not verified", "Deviations". Wait for CI
   (`gh pr checks --watch`) and fix failures.
5. Do not merge your PR; the lead reviews and merges.
6. Keep the PR to your issue. If you must touch another module's public
   contract, update `docs/ARCHITECTURE.md` in the same PR and call it out.

## Implementation rules

- Kotlin + Jetpack Compose; Gradle Kotlin DSL; JDK 17; versions only in
  `gradle/libs.versions.toml`.
- Offline-first: Room is the UI's source; network fills it.
- WorkManager for background work; foreground (dataSync) only for
  user-visible long transfers and sync runs.
- The sync engine is pure Kotlin, deterministic and unit-tested on the JVM.
- Follow the `filex sync` rules (ADR-0004); a failed sync must never delete data.
- filex (MIT) code may be ported with a "Ported from BRF-Tech/filex v0.62.1
  <path> (MIT)" header. No code from Seadroid or any AGPL/GPL source.
  MIT-compatible dependencies only; record each in `docs/DEPENDENCIES.md`.
- Tokens only in `TokenStore` (Keystore-backed); never in logs, fixtures,
  screenshots, test reports or diagnostics.
- Unknown JSON fields are ignored; missing optional fields degrade gracefully.
- English for code, comments and documentation; mirror every user-visible UI
  string into every supported locale (`values/` plus its locale mirrors; see
  `docs/LOCALIZATION.md`).
- Do not add or remove comments that are unrelated to your change.

## Security and safety

- Never commit tokens, keystores, signing passwords or `local.properties`.
- Never run write/destructive tests against the production `f.mgr.sh`. Use
  `scripts/filex-test-server.sh` (disposable local filex v0.62.1 in Docker).
  Read-only browsing of f.mgr.sh for a manual check is allowed only with a
  token the owner gave you; you normally have none.
- Never change production infrastructure (the `p50-infra` repository, DNS,
  the filex server configuration).
- Do not weaken TLS verification to make a self-signed server work.

## Verification

- Every change: build + unit tests + lint for the touched modules, then CI.
- Sync engine changes: the ADR-0004 matrix rows they touch.
- API changes: MockWebServer tests; integration tests against the local
  v0.62.1 server when `integrationTest` exists (T-19).
- UI changes: if no emulator/device is available to you, say so under
  "Not verified" and describe the manual steps; the lead verifies on a device.
