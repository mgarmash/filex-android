# T-21 Account-scoped repositories, credentials and connections

Epic: #54 (multi-server). Requirements: MS-1, MS-2; NFR-2/3.
Depends on: T-20. Parallel with: nothing until merged; T-22 and T-23 branch
from it.

## Goal

Remove the ambient "current server" from the data plane. Credentials,
FilexClient instances, uploader instances, repository operations and 401
handling are resolved for an explicit `AccountId`. The UI may still show only
the migrated legacy account.

Read first: ADR-0008 sections 1, 2, 4 and 6; ADR-0002; T-02, T-04, T-05, T-07,
T-09 and T-13.

## Scope

- Finish the production `TokenStore` contract:
  `save(accountId, token)`, `read(accountId)` and `clear(accountId)`, with a
  distinct AndroidKeyStore alias per account. Remove single-account accessors
  after all callers migrate.
- Refactor settings:
  - app-global preferences stay in `SettingsStore`;
  - add `activeAccountId` and `lastShareAccountId`;
  - add `PendingAuth.accountId` (null = add account; non-null = re-auth);
  - stop treating server URL/profile/capabilities/UnifiedPush registration as
    global settings.
- Refactor `AccountRepository` into the account directory specified in
  ADR-0008: observe accounts, observe active account, select active account,
  per-account auth state, and internal operations needed by T-25 for
  add/rename/sign-out. UI remains single-account in this task.
- Introduce `AccountConnectionProvider` and make connection caching key on
  `(accountId, normalizedServerUrl, diagnosticsLogging)`. Token providers are
  captured per account when the client is constructed.
- Remove global 401 mutation. Wire a per-client unauthorized callback (or an
  equivalent explicitly tagged interceptor) so a 401 marks only the owning
  account `Reauthenticate`.
- Make repository mutation/server-call signatures account-explicit:
  browse refresh/observation, pin mutations/availability, transfer enqueue,
  share create/revoke/refresh, notification refresh/mark-read. Aggregate reads
  may expose all accounts only where ADR-0008 permits them.
- Namespace thumbnail cache keys with the account id; do not rely on the URL
  alone for protected thumbnails.
- Implement a scoped account-wipe primitive used later by T-25. It must be
  callable without touching app-global settings or other accounts.
- Update architecture documentation for implemented contracts.

Temporary active-account fallbacks are allowed only in UI/view-model adapter
edges that T-25/T-26 rewrite. They are forbidden in workers, transfer/sync
executors, DAOs and DocumentsProvider backend logic.

## Tests

- TokenStore tests: independent values and deletion for two account ids; no
  plaintext tokens in files/log output.
- Connection-provider tests: same base URL with two account ids creates two
  clients/token providers; changing active account does not mutate either.
- MockWebServer tests: a 401 on account A marks only account A; account B
  remains signed in and usable.
- Repository isolation tests with two accounts and identical remote paths:
  browse cache, pin lookup/absorption, share cache and notification state do
  not cross accounts.
- Pending-auth serialization tests for add-account versus re-auth.
- Regression tests proving legacy migrated account behavior still matches the
  one-account MVP behavior.

## Acceptance

`scripts/gradlew-locked :core:data:testDebugUnitTest :app:testDebugUnitTest` is
green, and `scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. No DAO or executor method may compile with an implicit active-account
lookup; the PR describes the remaining temporary UI shims.

## Out of scope

- Worker unique names, sync execution and transfer execution (T-22).
- UnifiedPush runtime behavior (T-23).
- DocumentsProvider ids (T-24).
- Account creation, switching or sign-out UI (T-25).
