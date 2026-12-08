# T-25 Account management, switching, scoped sign-out and share target

Epic: #54 (multi-server). Requirements: MS-1, MS-3, MS-4, MS-6; FR-1/3/8;
NFR-3/8. Depends on: T-22, T-23 and T-24. Parallel with: nothing; this is the
first user-visible multi-account task.

## Goal

Let a person add several accounts, see per-account auth state, switch quickly
between them, re-authenticate one account, share incoming files to a chosen
account and sign out of one account without damaging any other.

Read first: ADR-0008 sections 4, 6, 8, 9, 10 and 11; ADR-0002; T-07, T-09,
T-13 and T-15.

## Scope

- Implement account management UI:
  - account list with host, user/email, display name, active marker and
    problem/re-auth state;
  - add account through the existing browser hand-off / paste-token flows;
  - optional user-editable display name;
  - duplicate `(normalizedServerUrl, user.id)` detection with a clear error;
  - per-account re-auth using `PendingAuth.accountId`; changing `user.id` for
    the same account remains forbidden.
- Add the fast account switcher to the server/storage surface specified in
  ADR-0008. Before T-26 it may sit on the existing storage list, but it must
  already follow the switching rules: never carry a path across accounts and
  never affect background work.
- Persist and use `activeAccountId` as a UI default only. Remember the last
  server-scoped location per account where the current navigation model makes
  this possible.
- Implement scoped sign-out exactly as ADR-0008 section 11: cancel only the
  account tag, unregister only its UnifiedPush instance, delete only its token,
  mirror/cache directories and cascading rows, and update active/share defaults.
  Require the same kind of explicit confirmation as current destructive
  sign-out.
- Update settings surfaces so account-specific notification/push controls act
  on a chosen account while global sync/cache/transfer settings remain global.
- Make `ShareTargetActivity` account-aware:
  - one account: current flow unchanged;
  - several accounts: account picker defaulting to `lastShareAccountId`, then
    the existing folder picker for that account;
  - enqueue with the selected account id and persist that choice.
- Ensure external entry points that open transfers/notifications retain or
  resolve account identity. Ambiguous legacy intents use the documented legacy
  fallback rather than guessing a different account.
- English and Russian strings for every new user-visible text, including error
  and confirmation copy.
- Update architecture documentation for implemented contracts.

## Tests

- ViewModel/repository tests for add, duplicate rejection, rename/display name,
  active selection and per-account re-auth state.
- Robolectric or navigation tests for switcher behavior: paths are not reused
  across accounts and background scheduling APIs are not called on switching.
- Scoped sign-out tests with two accounts and fixture data in every table:
  account A rows/token/mirror/cache disappear; account B rows and app-global
  settings remain byte-for-byte intact.
- Share-target tests cover one-account compatibility, multi-account explicit
  choice, remembered default and cancellation without enqueue.
- Pending-intent tests cover account-aware routing and legacy fallback.
- EN/RU resource completeness test or lint remains green.

## Acceptance

`scripts/gradlew-locked :app:testDebugUnitTest :app:lintDebug` is green, and
`scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. Manual device/emulator steps must include two test accounts, one
scoped sign-out and one incoming share; if no device is available, list them
under "Not verified".

## Out of scope

- The permanent Servers → storages → files home root (T-26).
- Two-server integration/release hardening (T-27).
- Per-account network schedules and unified cross-account bell/share lists
  (deferred by ADR-0008).
