# T-04 Data layer: Room schema v1, token storage, settings

Epic: #1 (and #2/#3 storage). Requirements: FR-1 (token), FR-4 (pin
persistence), NFR-2, NFR-3, NFR-4. Depends on: T-01. Parallel with T-02, T-03.

## Goal

`:core:data` provides the database, DAOs, `TokenStore` and `SettingsStore`
described in docs/ARCHITECTURE.md and ADR-0002, tested on the JVM with
Robolectric. Repositories that need the API come in later tasks.

## Scope

- `FilexDatabase` (Room, KSP, `exportSchema = true`, schemas in
  `core/data/schemas/`), version 1, every table of ARCHITECTURE.md
  "Room schema v1" with the listed columns, keys, indices
  (`remote_entries.parent`, `baseline.pin_id`, `sync_issues.pin_id`,
  `transfers.state`) and FK cascades. Enums stored as TEXT via
  `TypeConverter`s.
- DAOs with the queries the next tasks need (write them now, test them now):
  - `RemoteEntryDao`: `observeChildren(parent): Flow<List<RemoteEntryRow>>`
    ordered dirs first then name (case-insensitive, `COLLATE NOCASE`),
    `replaceChildren(parent, rows, fetchedAt)` in one `@Transaction`
    (delete by parent + insert + upsert `folder_fetches`), `get(path)`.
  - `PinDao`: insert, delete, `observeAll()`, `getByPath`, `findCovering(path)`
    (the pin whose `remote_path` equals the path or is a prefix at a `/`
    boundary or is the storage root), `findInside(prefix)` (pins under a
    folder, for absorb), update status/progress fields.
  - `BaselineDao`: `load(pinId)`, `replaceAll(pinId, rows)` (`@Transaction`
    delete+insert, must handle 20 000 rows: insert in batches of 500),
    `count(pinId)`, `rekey(fromPinId, toPinId, prefix)`.
  - `SyncIssueDao`, `TransferDao` (observe queue ordered by created_at,
    update progress, next QUEUED), `UploadBookmarkDao`, `ShareDao`,
    `NotifStateDao`, `ShownNotificationDao` (insert-or-ignore, prune older
    than), `LogEventDao` (insert + trim to the newest 2 000 rows).
- `TokenStore` (ADR-0002): `suspend fun save(token: String)`,
  `suspend fun read(): String?`, `suspend fun clear()`; AES/GCM/NoPadding with
  a 256-bit AndroidKeyStore key alias `filex_token_key`; ciphertext and IV
  base64 in Preferences DataStore file `secure`. An undecryptable value →
  `read()` returns null and clears it (logs a redacted warning). Behind an
  interface `SecretCipher` so tests use a fake cipher (Robolectric has no
  AndroidKeyStore).
- `SettingsStore` (Preferences DataStore `settings`): typed `Flow`s + setters
  for: `serverUrl`, `account` (JSON of `Account`), `serverInfo` (JSON of
  `ServerInfo` + fetchedAt), `syncInterval` (enum `M15, M30, H1, H6, MANUAL`,
  default `H1`), `wifiOnly` (false), `chargingOnly` (false), `transfers` (3),
  `viewCacheLimitBytes` (1 GiB), `notificationCategories` (set of enabled
  category ids, defaults per ADR-0005), `pendingAuth` (state, verifier,
  serverUrl, createdAt — or null), `unifiedPushEnabled` (false),
  `onboardingDone` (false), `theme` (SYSTEM/LIGHT/DARK).
- `Wipe` utility: `suspend fun wipeAll(context)` = clear DB (close + delete),
  DataStores, TokenStore key, `filesDir/pins`, `cacheDir` children
  (used by sign-out; T-07 calls it).
- Manifest of `:core:data`: nothing exported.

## Tests (Robolectric, `:core:data:testDebugUnitTest`)

- Every DAO method above, including: `replaceChildren` atomicity (observer sees
  old list then new list, never empty in between — collect with Turbine),
  ordering with mixed case, `findCovering` with `a://x`, `a://xy`, `a://`,
  baseline 20 000 rows replace under 3 s on the JVM, cascade delete of pin
  removes baseline and issues, log trim.
- `TokenStore` with a fake cipher: round trip, clear, corrupted ciphertext →
  null. `SettingsStore` defaults and round trips.
- Room schema JSON for version 1 exists and is committed.

## Acceptance

- `scripts/gradlew-locked :core:data:testDebugUnitTest :core:data:lintDebug` green; CI green.
- No token or secret value appears in any log statement (grep for `Log.` and
  logger calls in the module during review).

## Out of scope

Repositories that call the network, `RoomSyncStateStore` (T-10), UI.
