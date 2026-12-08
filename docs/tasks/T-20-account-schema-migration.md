# T-20 Account identity schema v3 and v0.1 migration

Epic: #54 (multi-server). Requirements: MS-1, MS-2; also protects NFR-3/4/6.
Depends on: the complete MVP v0.1 task chain (T-01…T-19). Parallel with:
nothing; this is the foundation of the v0.2 wave.

## Goal

Introduce the first-class account model and migrate every existing v0.1.x
installation to schema v3 without losing pins, mirrors, transfer rows, upload
bookmarks, share cache, notification state or credentials. After this task the
app still behaves as a one-account app, but every account-owned table already
carries `account_id`.

Read first: ADR-0008 sections 1–5, ADR-0001, ADR-0003, T-04, T-11 and
`docs/ARCHITECTURE.md` schema v3 contract.

## Scope

- Add `AccountId` and `ServerAccount` to the shared model as specified in
  ADR-0008, including the deterministic `LEGACY_ACCOUNT_ID`.
- Create Room schema v3:
  - `accounts` and `push_registrations` tables;
  - explicit `account_id` ownership and the composite keys/indices/foreign-key
    cascades fixed in ADR-0008;
  - exported `3.json` schema.
- Implement `MIGRATION_2_3` as a table-rebuild migration. Preserve existing pin
  ids, transfer ids, timestamps, cursors, baselines, bookmark keys,
  notification high-water marks and shown bell ids. Every copied row is owned
  by `LEGACY_ACCOUNT_ID`.
- Implement startup `AccountMigrationManager`:
  - read legacy server URL/profile/server-info/UnifiedPush values from the
    current DataStore keys;
  - update the inserted legacy account row and push registration;
  - re-encrypt the legacy token under the per-account credential contract;
  - move `filesDir/pins/<storage>` to
    `filesDir/pins/<legacyAccountId>/<storage>` idempotently;
  - recompute unfinished managed-cache download rows to the legacy account's
    scoped view-cache paths and reset their partial byte counters, then clear
    only the unscoped view cache (an evictable cache); never touch user mirrors
    or SAF destinations;
  - write the completion marker only after copied data is durable, then clean
    up legacy keys as a separately journaled best-effort step (crash-safe in
    both directions).
- Update `PinRoots` and immediate call sites enough to compile with an explicit
  account id. Temporary legacy-account shims are allowed only where T-21/T-22
  replace them; every shim must be marked `TODO(T-21)` or `TODO(T-22)` and must
  not infer a different account.
- Keep `UploadBookmarkStore` digest generation unchanged
  (`sha256(baseUrl|remote|localId)`); scope storage by account instead.
- Update `docs/ARCHITECTURE.md` to remove the "planned" marking for contracts
  actually implemented in this PR.

Do not expose UI for adding accounts. Do not change worker names or push
routing in this task.

## Tests

- Room migration test using a real v2-shaped database populated in every
  affected table, including nested pins, sync issues, transfers in every
  represented state, upload bookmarks, shares and notification rows.
- Migration test assertions cover composite uniqueness: after migration, the
  same path can be inserted for a second test account but not twice for the
  legacy account.
- Migration-manager tests with fake file systems/DataStore/cipher:
  - normal happy path, including an unfinished cache download whose row is
    retained but pointed at the scoped cache path;
  - crash/restart idempotence;
  - source and destination mirror directories both present → visible migration
    failure, no deletion/merge;
  - empty/never-signed-in v0.1 install → placeholder account is removed and the
    result is zero accounts;
  - missing legacy metadata with surviving rows → visible failure state,
    database rows preserved.
- Token migration test proves the old ciphertext is not left active and the new
  scoped read returns the original token.
- DAO negative tests for account filtering on identical paths/server-local ids.

## Acceptance

`scripts/gradlew-locked :core:data:testDebugUnitTest :core:data:lintDebug` is
green, and `scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. The migration test name and output are quoted in the PR. The v3 schema
JSON is committed.

## Out of scope

- Multi-account UI or switching.
- Account-scoped WorkManager names and execution (T-22).
- UnifiedPush runtime routing (T-23).
- DocumentsProvider multi-root ids (T-24).
