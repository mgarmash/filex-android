# T-26 Servers → storages → files home hierarchy

Epic: #54 (multi-server). Requirements: MS-4, MS-5; FR-2/4/8; NFR-5/8.
Depends on: T-25. Parallel with: nothing; T-27 follows it.

## Goal

Make the Files tab match the product hierarchy at all times: a person starts
at the list of servers, enters one server's storages, then browses files. Fast
switching preserves independent per-account locations and never rewrites paths
between servers.

Read first: ADR-0008 section 10; ADR-0001 navigation decision; T-08, T-11,
T-15 and T-17.

## Scope

- Implement the planned route contract:
  - `Servers` as the Files home root;
  - `Storages(accountId)`;
  - `Folder(accountId, path, selectedPath?, trashPath?)`;
  - account-aware `PinDetail`, `Shares` and `Notifications` routes;
  - account-management routes from the same graph.
- Build the Servers screen: account display name/host/user, active marker,
  sync/auth/problem state and an accessible enter action. Include add-account
  entry points required by ADR-0008.
- Put the account switcher in the server-scoped top app bar on narrow layouts
  and the equivalent navigation surface on wide layouts. Implement the exact
  ADR-0008 behavior: replace the server-scoped subtree with the target
  account's remembered location or its storage list; never carry a remote path
  across accounts.
- Remember the last server-scoped location per account. Restore it after
  process death where safe; invalid/deeply missing locations fall back to
  `Storages(accountId)`.
- Group or label aggregate Offline and Transfers screens by account. Mutations
  and detail navigation must pass the row's account, not the active account.
- Update deep-link handling so every new link carries account identity. Legacy
  notification links use the ADR-0008 fallback. Invalid/unknown accounts land
  on `Servers` with a non-destructive error state.
- Preserve bottom-bar behavior and adaptive shell conventions. With one account
  the hierarchy still exists; do not special-case it away.
- English and Russian strings, content descriptions and large-font behavior for
  all new UI.
- Update architecture documentation for implemented routes/contracts.

Detailed Compose visual design is implementation scope, but navigation state,
fallbacks and account semantics are not negotiable.

## Tests

- Navigation tests for the full hierarchy, back behavior, process-death state
  restoration and deep links with valid/invalid/missing account ids.
- Switcher tests: two accounts with identical folder names do not cross paths;
  each account restores its own last location.
- Route serialization tests cover special characters and escaped slashes in
  remote paths without confusing the account component.
- Offline/Transfers tests prove detail actions use row ownership rather than
  active account.
- Accessibility checks or tests for account rows and switcher labels.
- Existing browse regression tests updated for account-aware routes remain
  green.

## Acceptance

`scripts/gradlew-locked :app:testDebugUnitTest :app:lintDebug` is green, and
`scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. Manual acceptance on a device/emulator: start at Servers, enter two
accounts, browse nested folders in both, switch rapidly, rotate/process-restore
and verify each account remains in its own location. If unavailable, list it
under "Not verified".

## Out of scope

- Cross-account search/copy/move or unified bell/share screens.
- Visual polish beyond the existing shell conventions.
- Final two-server migration/integration hardening (T-27).
