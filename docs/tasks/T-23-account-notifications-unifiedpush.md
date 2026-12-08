# T-23 Account-scoped notifications and UnifiedPush

Epic: #54 (multi-server). Requirements: MS-3, MS-6; FR-7/8; NFR-3/4.
Depends on: T-21. Parallel with: T-22/T-24; required before T-25.

## Goal

Bell polling, Android notification identity, deep links and UnifiedPush
registration operate independently for every signed-in account. The same
server-local bell id on two accounts never deduplicates or marks the other
account's row.

Read first: ADR-0008 sections 2, 5, 7 and 8; ADR-0005; ADR-0002; T-13, T-14
and the vendored filex v0.62.1 bell/push API notes.

## Scope

- Make all notification DAO/repository operations account-explicit. The
  high-water mark and shown-notification ledger are per account.
- Split foreground polling into a deterministic per-account loop. Continue
  polling other accounts when one account is offline, unauthorized or failing.
- Implement notification worker names/tags from ADR-0008:
  `notif-poll-<accountId>` and `notif-now-<accountId>`, tagged
  `account:<accountId>`, with input validation.
- Implement compatibility cancellation/requeue of legacy `notif-poll` and
  `notif-now` work after migration.
- Include the account id in Android notification tags and pending-intent
  identity. Deep links carry `nav_account_id`; old intents without it use the
  ADR-0008 legacy fallback.
- Implement `push_registrations` behavior:
  - migrated legacy account keeps UnifiedPush `INSTANCE_DEFAULT`;
  - newly registered accounts use `acct-<accountId>`;
  - store the instance mapping and per-account endpoint hash/device id/reauth
    state;
  - route `FilexPushService` endpoint/message/unregistered events by instance;
  - unregister only the target account's connector instance.
- Keep the server subscription model session-only and best-effort exactly as in
  ADR-0005. Password/TOTP input is scoped to the account being registered.
- Adapt existing notification settings plumbing so it can operate on a supplied
  account, even though account picker UI is T-25.
- Update architecture documentation for implemented contracts.

## Tests

- DAO/repository tests: bell id `42` on account A does not dedupe, mark read or
  advance the high-water mark of account B.
- Polling tests: account A throws/401s while account B still refreshes and
  posts notifications.
- Worker-name and legacy cancellation/requeue tests parallel to T-22.
- Push-service unit tests route default and `acct-…` instances to the correct
  account, ignore unknown instances safely and redact endpoints in logs.
- Registration-state tests cover independent enable/disable and independent
  reauth-required state for two accounts.
- Deep-link tests cover account-aware new intents and the legacy fallback.
- Existing T-13/T-14 one-account regression tests remain green.

## Acceptance

`scripts/gradlew-locked :core:data:testDebugUnitTest :app:testDebugUnitTest` is
green, and `scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. Quote the duplicate-bell-id isolation test in the PR.

## Out of scope

- Account picker UI in Settings/Notifications (T-25).
- Cross-account unified bell list (deferred by ADR-0008).
- Any change to the filex server or production push infrastructure.
