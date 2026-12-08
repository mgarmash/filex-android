# T-27 Multi-account hardening, migration QA and release checks

Epic: #54 (multi-server). Requirements: MS-1…MS-6; NFR-4/6/9/10.
Depends on: T-25 and T-26. Parallel with: nothing; this closes the v0.2 epic
implementation wave.

## Goal

Prove the complete multi-account system against real filex v0.62.1 servers and
real upgrade fixtures before release. Close gaps found in end-to-end use rather
than declaring victory from unit tests alone.

Read first: ADR-0008 (all sections), ADR-0004, ADR-0005, ADR-0006, T-18, T-19
and `docs/TEST-MATRIX.md`.

## Scope

- Extend disposable-server test infrastructure so tests can run two independent
  filex v0.62.1 instances (or clearly separated isolated instances) without
  touching production.
- Add JVM integration coverage for the highest-risk matrix:
  - same remote path pinned on both servers with diverging content;
  - simultaneous sync runs and transfers;
  - one server stopped while the other continues;
  - one account 401/re-auth while the other remains healthy;
  - bell id overlap and independent mark-read state;
  - selective sign-out while work is queued/running.
- Add a checked-in or generated v0.1.x upgrade fixture exercising schema v2,
  legacy DataStore keys, token ciphertext shape and mirror layout. Run the full
  migration path and then perform browse/pin/sync/transfer smoke operations as
  the migrated account.
- Exercise crash/idempotence cases around SQL migration, mirror move and legacy
  WorkManager cancellation/requeue. Failed migration must never delete source
  or destination data.
- Validate SAF compatibility behavior on an emulator/device if available:
  migrated document ids where possible, new per-account roots, and documented
  tree re-grant behavior.
- Validate UnifiedPush registration routing with two connector instances as far
  as local infrastructure allows; otherwise produce a focused unit-test matrix
  and list live distributor verification under "Not verified".
- Update release/upgrade notes, QA checklist, README/user docs where behavior
  changes, and remove remaining "planned" markers from implemented
  architecture contracts.
- Run the ADR-0004 sync regression matrix for at least the migrated account
  and one added account. Any regression blocks release.

No production server writes are allowed. Read-only production checks remain
subject to the repository security rules.

## Tests

- All tests required by T-20…T-26 remain green.
- New integration tests named above are deterministic and clean up containers,
  accounts, pins and local directories.
- Migration QA produces a written matrix in the PR: fresh install, upgrade with
  no pins, upgrade with pins/queue/notifications, interrupted migration restart,
  second-account addition, selective sign-out.
- Diagnostics audit: logs contain account labels but no tokens, endpoint URLs,
  auth headers or unredacted server secrets.
- Storage audit: no cross-account mirror sharing; no orphan growth beyond the
  documented cache policy after repeated sync/sign-out cycles.

## Acceptance

`scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. `scripts/gradlew-locked integrationTest` is green against the
two-server disposable setup. CI is green. The PR includes the upgrade matrix
and either device evidence or explicit "Not verified" entries for device-only
SAF/push behavior.

## Out of scope

- Play Store release mechanics.
- Cross-account unified notification/share UX, search, copy/move or per-account
  network schedules (still Later unless the owner reprioritizes).
- Changes to production filex infrastructure.
