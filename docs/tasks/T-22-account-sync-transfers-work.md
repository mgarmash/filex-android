# T-22 Account-scoped sync, transfers, mirrors and WorkManager

Epic: #54 (multi-server). Requirements: MS-2, MS-3; FR-3/4/5; NFR-4.
Depends on: T-21. Parallel with: T-23; required before T-24 and T-25.

## Goal

Make sync and transfer execution independent per account. The account that
created a pin or transfer is the only account whose server, token, mirror and
ledger can be used for it, regardless of which account is active in the UI.

Read first: ADR-0008 sections 2, 3, 5 and 7; ADR-0003; ADR-0004; T-09, T-10,
T-11 and T-16.

## Scope

- Complete `PinRoots` migration to
  `filesDir/pins/<accountId>/<storage>/<path…>` and remove every remaining
  unscoped pin-mirror shim.
- Scope the view cache to `cacheDir/open/<accountId>/<sha1(remotePath)>`.
  Legacy unscoped entries may be swept as cache; never sweep account-scoped
  mirrors as cache.
- Make `SyncRunner`, pin scheduling, freshness collection and foreground sync
  resolve `ServerConnection` from `pin.accountId` rather than the current
  account.
- Implement the ADR-0008 worker names and tags:
  - periodic `sync-account-<accountId>`;
  - pin `sync-<accountId>-<pinId>`;
  - transfer `transfer-<accountId>-<transferId>`;
  - tag every one with `account:<accountId>` and pass/validate both ids where
    applicable.
- Implement compatibility cancellation/requeue for legacy `sync-all`,
  `sync-<pinId>` and `transfer-<id>` work after migration. It must be
  idempotent and must not duplicate unfinished work.
- Replace the global periodic sync-all scheduler with per-account periodic
  workers. Manual "sync all" fans out to all signed-in accounts but remains a
  UI action, not a durable global worker identity.
- Make `TransferExecutor` resolve server connection and upload bookmark store
  by the transfer row's account. Keep the upload digest algorithm unchanged;
  use the scoped bookmark table key.
- Add a selective cancellation helper for `account:<accountId>` suitable for
  T-25 sign-out. It must not use `WorkManager.cancelAllWork()`.
- Keep cache-sweep workers global where ADR-0008 says they are global; ensure
  they understand both account-scoped directories and legacy leftovers during
  migration.
- Update architecture documentation for implemented contracts.

No UI for adding a second account is allowed yet; tests may create account rows
directly.

## Tests

- Unit test the exact worker-name contract for two account ids, including the
  reserved legacy id, and assert no legacy/new collisions.
- Worker validation tests: row account mismatch or deleted row is no-op
  success, never a fallback to the active account.
- WorkManager scheduling tests with fake ids prove `KEEP` semantics are per
  account+pin/transfer.
- Mirror isolation test: same remote path pinned in two test accounts creates
  two distinct directories and baselines; local edit in one mirror produces no
  scan/ledger effect in the other.
- Transfer tests: same file name/path queued to two accounts executes with the
  correct token/base URL; cancellation by one account tag leaves the other
  running/queued.
- Upload bookmark test proves pre-upgrade digest keys still match after the
  scoped lookup is introduced.
- Migration compatibility test covers cancellation and requeue of unfinished
  legacy pin/transfer work without duplication.

## Acceptance

`scripts/gradlew-locked :core:data:testDebugUnitTest :app:testDebugUnitTest` is
green, and `scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. Quote the identical-path isolation test and worker-name collision
test in the PR.

## Out of scope

- Notification polling/push workers (T-23).
- DocumentsProvider account-aware ids (T-24).
- User-visible account addition/switching/sign-out (T-25).
