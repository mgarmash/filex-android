# T-24 Multi-root DocumentsProvider

Epic: #54 (multi-server). Requirements: MS-2, MS-6; FR-4; NFR-4.
Depends on: T-22. Parallel with: T-23; required before T-25.

## Goal

Expose one Android DocumentsProvider root per signed-in account and make every
public document id account-aware, without weakening path traversal protection
or opening the wrong mirror.

Read first: ADR-0008 section 9; ADR-0003; T-16; the current
`PinsDocumentsProvider`/`PinsDocumentsBackend` contract.

## Scope

- Keep provider authority `${applicationId}.documents` unchanged.
- Publish roots dynamically from `accounts`:
  - root id/document id `account:<accountId>`;
  - title `filex – <display name or host>`;
  - summary containing server URL and user/email;
  - unavailable/re-auth accounts still appear with a non-interactive or clearly
    marked unavailable state rather than resolving another account.
- Change canonical document ids to `pin:<accountId>:<pinId>:<rel>` everywhere:
  projection, child documents, open, delete, rename and sync invalidation.
- Implement the limited legacy compatibility shim from ADR-0008:
  - accept old `pin:<pinId>:<rel>` ids only when the preserved globally unique
    pin id resolves unambiguously to one account;
  - never emit legacy ids in new listings;
  - document that legacy tree grants may need re-granting.
- Resolve mirror paths only through the pin row's account and the new
  account-scoped `PinRoots` layout.
- Make provider-triggered sync scheduling use `sync-<accountId>-<pinId>` and
  notify account-aware SAF URIs.
- Update architecture documentation and user-facing upgrade notes where the
  compatibility limitation is implemented.

## Tests

- Root projection test with two accounts verifies distinct roots, titles and
  summaries.
- Document id round-trip tests for directory pins, file pins, nested relative
  paths and empty relative paths.
- Legacy alias tests for migrated v0.1 pins; ambiguous/absent pins fail closed.
- Traversal/security tests remain or are extended: encoded separators, `..`,
  absolute paths and malformed account/pin components never escape the mirror.
- Same-path isolation test: identical pinned paths in two accounts open their
  own mirror bytes.
- Cancellation/removal test: after deleting one account row its root and
  document ids disappear while the other account remains accessible.
- Existing T-16 provider tests remain green after being updated to canonical
  ids.

## Acceptance

`scripts/gradlew-locked :app:testDebugUnitTest :app:lintDebug` is green, and
`scripts/gradlew-locked lintDebug testDebugUnitTest assembleDebug licenseeDebug`
is green. If no device/emulator is available, list the manual Files-app root
and re-grant checks under "Not verified".

## Out of scope

- On-demand download of unpinned content through SAF (still Later).
- Account creation UI (T-25).
- In-app hierarchical home redesign (T-26).
