# ADR-0008: Multi-account identity, isolation, migration and UX

Status: accepted (2026-12-08). Covers issue #54. Supersedes the MVP
single-account rows of ADR-0001 ("one server, one account per install") and the
unscoped pin-mirror layout of ADR-0003 for v0.2. The filex server compatibility
baseline (ADR-0006) and the sync rules (ADR-0004) are unchanged.

Superseding note for issue #69: the active-account mechanism, active-account
persistence and account-switcher UX described in the UX sections below are no
longer current. Navigation and Android surfaces still use explicit account ids,
per-account remembered browse locations remain, and all identity, isolation,
migration and background-execution contracts in this ADR remain authoritative.
Shares and notifications are reached per server rather than by following an
active account. Historical switcher text below is retained only as decision
history.

Superseding note for issue #84: the requirement below that the single-account
Files hierarchy still show `Servers` is no longer current. With exactly one
account the Files root collapses to that account's storage list; with several
accounts the `Servers → Storages → Folder` hierarchy remains. Deep links and
per-account remembered locations follow the active shape. All identity,
isolation, migration and background-execution contracts remain authoritative.

## Context

The owner actively uses two filex servers. v0.1 was deliberately single-account,
and that assumption is now embedded in the schema, credential storage, worker
names, Android provider ids and navigation. The v0.2 epic requires:

- several server+token pairs signed in at the same time;
- fast in-app switching without stopping background sync of the other accounts;
- a home hierarchy of servers → storages → files;
- strict isolation when the same remote path is pinned on two servers;
- migration of existing v0.1.x pins, mirrors, queues and notification state.

The audit below was made at commit `d959145` (current `main` when this ADR was
written). Line numbers are evidence, not stable contract references.

## Single-account assumptions in the current code

| Area | Current evidence | Multi-account failure |
| --- | --- | --- |
| Token storage | `TokenStore` has one `token_ciphertext`/`token_iv` pair (`core/data/src/main/java/io/github/mgarmash/filex/data/secure/TokenStore.kt:15-17`) and one Keystore alias `filex_token_key` (`.../secure/SecretCipher.kt`). | A second sign-in overwrites the first token. |
| Settings | One `serverUrl`, one serialized `Account`, one `ServerInfo` (`.../settings/SettingsStore.kt:33-39`), one pending auth attempt (`:53-68`) and one UnifiedPush registration (`:69-79`). | There is no account identity to attach to auth, push or cached capabilities. |
| Folder cache | `remote_entries.path` and `folder_fetches.parent` are global primary keys (`.../db/Entities.kt:11-33`). | The same `storage://path` on two servers overwrites the other server's listing. |
| Pins | `pins.remote_path` is globally unique (`.../db/Entities.kt:35-54`); lookup queries have no account dimension (`.../db/PinDao.kt:29-59`). | The same path cannot be pinned on two servers and parent/absorption rules can match the wrong server. |
| Baseline and issues | `baseline` is `(pin_id, rel)` and `sync_issues` references only `pin_id` (`.../db/Entities.kt:56-96`). | Pin ids currently make rows indirect-single-account; explicit ownership is needed for selective deletion and defensive isolation. |
| Transfers | `transfers.remote_path` has no account (`.../db/Entities.kt:98-119`); `TransferExecutor` uses the one current connection (`app/src/main/java/io/github/mgarmash/filex/work/TransferExecutor.kt:74-82`). | A queued row cannot say which server/token should execute it; switching accounts would execute it against the wrong server. |
| Upload bookmarks | Rows are keyed only by an opaque digest (`.../db/Entities.kt:121-133`). The digest input is `baseUrl|remote|localId` (`core/api/src/main/java/io/github/mgarmash/filex/api/upload/Uploader.kt:251-252`). | Two users on the same server can collide; rows also cannot be wiped per account. |
| Shares | `shares_cache.id` is the server id and therefore unique only within one server (`.../db/Entities.kt:135-147`); `ShareDao.replaceAll` deletes every row (`.../db/ShareDao.kt:15-19`). | Refreshing account A erases or overwrites shares of account B. |
| Notification state | `notif_state.id = 1` and `shown_notifications.id` are global (`.../db/Entities.kt:149-160`). | Bell ids and high-water marks from different servers collide. |
| Pin mirror layout | Mirrors are `filesDir/pins/<storage>/<path>` (`core/data/src/main/java/io/github/mgarmash/filex/data/syncstore/PinRoots.kt:7-24`). | Identical remote paths on two servers share one working copy and one sync baseline semantics, violating the conflict policy. |
| View cache | Managed download files are `cache/open/<sha1(remotePath)>/<name>` (`core/data/src/main/java/io/github/mgarmash/filex/data/repo/TransferRepository.kt:193-198`). | The same remote path opened through two accounts collides in cache and sign-out cannot delete only one account's cached views. |
| Thumbnails | Coil receives the absolute server+thumbnail URL as the model (`app/src/main/java/io/github/mgarmash/filex/ui/browse/BrowseScreens.kt:856-861`) built without account identity (`.../ui/browse/BrowseOrdering.kt:27-30`). | Two users on one server can share cached protected thumbnails when URLs coincide. |
| WorkManager names | `sync-<pinId>` (`app/src/main/java/io/github/mgarmash/filex/work/SyncPinWorker.kt:9,36`), `transfer-<id>` (`.../work/WorkManagerTransferScheduler.kt:61`), `sync-all` (`.../work/SyncAllWorker.kt:32`), `notif-poll` and `notif-now` (`.../work/NotificationPollWorker.kt:58-59`). | Names do not identify the account for scheduling, cancellation, diagnostics or sign-out; legacy names also need an upgrade path. |
| Container and API singletons | One token provider (`app/src/main/java/io/github/mgarmash/filex/AppContainer.kt:102-104`), repositories choose the one `serverUrl` (`:154-162,223-235`), `ServerConnectionFactory` caches one base URL (`app/src/main/java/io/github/mgarmash/filex/work/ServerConnectionFactory.kt:20-56`), and a global 401 interceptor mutates the one auth state (`AppContainer.kt:333-343`). | Background work depends on whichever account is ambient/current instead of the account that owns the row. |
| Navigation and shell | Routes carry only paths or pin ids (`app/src/main/java/io/github/mgarmash/filex/nav/Routes.kt:8-52`); the shell starts directly at `Storages` (`app/src/main/java/io/github/mgarmash/filex/ui/shell/FilexShell.kt:235-244`) with global bottom tabs. | A deep link or restored back stack cannot identify the account; there is no servers level in the hierarchy. |
| DocumentsProvider | Authority `${applicationId}.documents` (`app/src/main/AndroidManifest.xml:86-94`) exposes one root; document ids are `pin:<pinId>:<rel>` (`app/src/main/java/io/github/mgarmash/filex/provider/PinsDocumentsProvider.kt:356-364,477`). | Public ids do not encode the account and root presentation cannot represent several servers. |
| Share-target flow | `ShareTargetActivity` accepts the one current connection immediately (`app/src/main/java/io/github/mgarmash/filex/ShareTargetActivity.kt:130-139`) and enqueues without account identity. | Incoming shares cannot choose or later execute for the intended server. |
| Sign-out | `AccountRepository.signOut()` cancels all work and wipes everything (`core/data/src/main/java/io/github/mgarmash/filex/data/repo/AccountRepository.kt:309-328`); `Wipe.wipeAll` deletes both DataStores, the database, all pins and all caches (`core/data/src/main/java/io/github/mgarmash/filex/data/Wipe.kt:13-25`). | Removing one server would destroy every other server's data. |

## Decision

### 1. Account is a first-class, stable identity

Introduce `AccountId` in `:core:model` as an opaque value class wrapping a
lowercase UUID string. New accounts receive a random UUID at first successful
sign-in. The reserved migration id is
`00000000-0000-4000-8000-000000000001` (`LEGACY_ACCOUNT_ID`) so a v0.1.x
install can be migrated deterministically by SQL and repaired idempotently after
a crash.

Introduce `ServerAccount` (name chosen to avoid confusion with the existing
wire-profile type `Account`):

```kotlin
data class ServerAccount(
    val id: AccountId,
    val serverUrl: String,       // normalized FilexClient base URL
    val userId: Long,
    val email: String,
    val username: String,
    val locale: String?,
    val displayName: String?,    // user-editable; null means derive one
    val serverInfo: ServerInfo?,
    val serverInfoFetchedAt: Long?,
    val createdAt: Long,
    val lastUsedAt: Long,
)
```

The database enforces `UNIQUE(server_url, user_id)`. This permits several
users on one server and prevents adding the same user on the same normalized
server URL twice. DNS aliases or alternate reverse-proxy paths are treated as
separate servers; detecting that they are the same installation is not reliable
and is out of scope.

"Active account" is only a UI preference and a default for incoming share
flows. It is never the execution context for background work. Every durable row
that needs a server carries `account_id`, and every worker resolves its
connection from that row.

### 2. One database, account-scoped composite keys

Use one Room database with explicit `account_id` ownership. Do not create one
database per account.

Room schema v3 becomes:

| Table | Planned key/ownership | Notes |
| --- | --- | --- |
| `accounts` | `id` TEXT PK; `UNIQUE(server_url, user_id)` | account metadata and cached capabilities |
| `remote_entries` | `(account_id, path)` PK; index `(account_id, parent)` | same remote path may exist once per account |
| `folder_fetches` | `(account_id, parent)` PK | |
| `pins` | global auto `id` PK; `account_id` FK; `UNIQUE(account_id, remote_path)`; `UNIQUE(account_id, id)` | global pin ids remain useful in diagnostics, but account is part of every public id and query |
| `baseline` | `(account_id, pin_id, rel)` PK; composite FK `(account_id, pin_id)` → `pins(account_id, id)` | redundant `account_id` is enforced defense in depth and makes selective deletion simple |
| `sync_issues` | auto `id`; composite FK `(account_id, pin_id)` → `pins(account_id, id)`; indexes `(account_id, pin_id)` | |
| `transfers` | global auto `id` PK; `account_id` FK; index `(account_id, state)` | execution always uses the row's account |
| `upload_bookmarks` | `(account_id, key)` PK | the digest algorithm itself remains unchanged so v0.1 staged uploads can resume |
| `shares_cache` | `(account_id, id)` PK | server-local share ids no longer collide |
| `notif_state` | `account_id` PK | one high-water mark per account |
| `shown_notifications` | `(account_id, id)` PK | |
| `push_registrations` | `account_id` PK; `enabled`, `distributor`, `endpoint_hash`, `device_id`, `registered_at`, `reauth_required`, `up_instance` | UnifiedPush state is per account |
| `log_events` | unchanged global ring buffer | diagnostics are device-wide; messages remain redacted and must include an account label rather than secrets when account-specific |

Every account-owned table has `account_id REFERENCES accounts(id) ON DELETE
CASCADE`. `baseline` and `sync_issues` retain pin cascades through the
composite foreign key above, so a row cannot accidentally pair account A with a
pin owned by account B. DAO methods
that read or write account-owned data take `AccountId` explicitly; no DAO may
infer an ambient account.

### 3. Disk, cache and bookmark isolation

Pinned mirrors move to:

```
filesDir/pins/<accountId>/<storage>/<path…>
```

A file pin still uses its parent directory as the sync-engine root. The account
id is a UUID-safe path segment and is never derived from user input. The same
remote path pinned on two servers therefore has two independent working copies,
baselines, conflict copies and delete propagation. This duplication is
intentional; deduplicating content across accounts is rejected because it would
make one account's sync decisions affect another account.

View-cache files become `cacheDir/open/<accountId>/<sha1(remotePath)>/<name>`.
The legacy unscoped view cache is not moved because it is explicitly a cache.
During migration, unfinished managed-cache download rows have `local_uri`
recomputed to the legacy account's scoped cache location and their byte counters
reset; the rows and their queue positions survive, but partial cache bytes may be
restarted. User SAF destinations and pin mirrors are never treated as cache.

Thumbnails remain in the Coil cache, but image request cache keys must include
the account id. Otherwise two accounts on one server could read each other's
cached protected thumbnails when URLs coincide.

Upload bookmark digest generation remains `sha256(baseUrl|remote|localId)`;
account separation is supplied by the scoped store and the composite primary
key. Changing the digest would orphan resumable v0.1 bookmarks for no benefit.

### 4. Credentials and settings

`TokenStore` becomes account-scoped:

```kotlin
suspend fun save(accountId: AccountId, token: String)
suspend fun read(accountId: AccountId): String?
suspend fun clear(accountId: AccountId)
```

Each account has its own AndroidKeyStore alias
`filex_token_<accountId>` and its own ciphertext/IV entries in the secure
DataStore. Token values never enter Room, logs, diagnostics or fixtures.

`SettingsStore` retains app-global choices: sync interval/network constraints,
transfer parallelism, cache limit, notification category defaults, theme,
browse sort, diagnostics logging and onboarding state. It gains
`activeAccountId` and `lastShareAccountId`. Per-account server URL, wire
profile, capabilities and UnifiedPush registration move to Room.

`PendingAuth` gains `accountId: AccountId?`: null means "add a new account";
non-null means re-authentication of that existing account. Only one interactive
browser flow is pending at a time, as now.

### 5. Migration from v0.1.x (Room v2 → v3)

Migration is two coordinated pieces:

1. `MIGRATION_2_3` (SQL) creates `accounts` and `push_registrations`, inserts
   the reserved legacy account row, rebuilds every account-owned table with the
   keys above, copies all existing rows with `account_id = LEGACY_ACCOUNT_ID`,
   and preserves pin ids, transfer ids, baselines, cursors, bookmarks,
   notification high-water marks and timestamps.
2. `AccountMigrationManager` (app startup, before workers or UI are allowed to
   use the database) reads the legacy DataStore values, updates the placeholder
   account with the normalized server URL and wire profile, re-encrypts the
   legacy token under the per-account alias, migrates legacy UnifiedPush
   metadata into `push_registrations` and moves mirrors. Only after all copied
   data is durable does it write the migration completion marker; legacy keys
   are then cleaned up as a separately journaled best-effort step. A crash
   before the marker leaves the inputs available for a rerun, while a crash
   after the marker cannot make migration repeat destructive work.

Mirror migration moves each `filesDir/pins/<storage>` directory to
`filesDir/pins/<legacyAccountId>/<storage>` using `Files.move` on the same
filesystem. It is idempotent: a missing source with an existing destination is
already-done; a source and destination both existing is a migration conflict
that is surfaced and leaves both untouched. Nothing is merged or deleted to
make migration convenient.

Legacy `server_url`, `account` and `server_info` are expected to exist together
for a signed-in v0.1.x install. If there is no legacy signed-in metadata, no
legacy token and no legacy account-owned rows (the normal never-signed-in or
already-signed-out v0.1.x install), the migration manager deletes the placeholder
account and the upgraded install starts with zero accounts. If metadata is
unreadable or inconsistent while rows do exist, the migration must not delete or
rewrite user data: it leaves the rows under the legacy account and surfaces a
blocking recovery state. A polished repair flow is deferred; the normal signed-in
v0.1.x path is covered by the required migration test.

Legacy upload bookmarks keep their old digest keys and remain resumable because
the digest algorithm is unchanged. Legacy `shown_notifications` and the
high-water mark are copied, so old bell history is not replayed.

WorkManager rows are outside Room. In the complete v0.2 implementation the
startup migration cancels the known legacy periodic names `sync-all`,
`notif-poll` and `notif-now`; it cancels legacy `sync-<pinId>` and
`transfer-<id>` names for rows present after the migration and re-enqueues
account-scoped equivalents for unfinished work. Cancellation/requeue is part of
T-22/T-23 because those tasks implement the new workers; T-20 must leave enough
migration state to make it idempotent. Intermediate T-20/T-21 builds may keep
legacy workers alive only through explicit legacy-account compatibility shims;
those shims are not part of the final contract.

The schema JSON for v3 is exported, and the migration test uses a real v2-shaped
database fixture populated in every affected table.

### 6. Connections, repositories and 401 attribution

`FilexClient` remains a single-server client. Multiplicity belongs in a new
account-scoped connection factory:

```kotlin
interface AccountConnectionProvider {
    suspend fun connection(accountId: AccountId): ServerConnection?
}
```

Connections are cached by `(accountId, normalizedServerUrl, diagnosticsLogging)`
and use a token provider bound at construction to that account. Switching the
active account never mutates an in-flight or cached connection.

The shared global 401 interceptor cannot know which account a request belonged
to and is removed from the trust path. The planned `FilexClient.Config` gains an
optional `onUnauthorized` callback (or equivalent per-client interceptor) wired
by the connection factory; it marks only that account as
`Reauthenticate`. Repository methods that perform server operations take an
`AccountId` explicitly:

- `BrowseRepository.observeFolder(accountId, path)`, `refresh(accountId, path)`;
- `PinRepository.pin(accountId, entry)`, `observePins(accountId?)` (nullable
  only for the aggregate Offline screen), `availability(accountId, path)`;
- `TransferRepository.enqueueDownload(accountId, ...)`, `enqueueUpload(accountId, ...)`;
- `ShareRepository` and `NotificationRepository` methods likewise.

Aggregate UI may query across accounts, but mutations and server calls may not.

### 7. WorkManager names, tags and collision analysis

New unique names:

| Work | Unique name | Required tags/input |
| --- | --- | --- |
| periodic sync fan-out | `sync-account-<accountId>` | `account:<accountId>`, `sync-account`; input `account_id` |
| one pin | `sync-<accountId>-<pinId>` | `account:<accountId>`, `sync-pin`; input both ids |
| one transfer | `transfer-<accountId>-<transferId>` | `account:<accountId>`, `transfers`; input both ids |
| notification polling | `notif-poll-<accountId>` | `account:<accountId>`, `notif-poll`; input `account_id` |
| immediate notification poll | `notif-now-<accountId>` | same |
| cache sweep | unchanged global `cache-sweep-*` | no account |

Collision analysis:

- Account ids are random UUIDs or the reserved legacy UUID, so two accounts
  cannot share a name component.
- Pin and transfer ids remain globally unique in the single database, but the
  account component is still required. It prevents mistakes if import/restore
  or a future database split changes id allocation, makes worker ownership
  visible, and lets sign-out cancel work by `account:<accountId>` without
  parsing names.
- New names cannot collide with legacy v0.1.x names because the legacy forms
  lack the account component. Compatibility cancellation is therefore safe.
- `sync-account-*` replaces the global periodic `sync-all`; a manual "sync all"
  action fans out to each account and does not need a durable global name.
- The same remote path on two accounts produces distinct pin rows, mirror roots
  and worker names. Unique-work `KEEP` semantics remain per pin, exactly as in
  ADR-0004.
- Workers validate that the row's stored `account_id` equals the input account
  before executing. A mismatched or deleted row is success/no-op, never an
  execution against the active account.

### 8. Notifications and UnifiedPush

Bell polling is independent per account. Notification Android tags include the
account id (for example `filex-<accountId>-<bellId>`), pending intents carry
`nav_account_id`, and deep links route to account-aware navigation. Old pending
intents without the extra can only belong to the migrated legacy account; when
exactly one migrated account exists they are routed there, otherwise they open
the notifications overview.

UnifiedPush already supports multiple registration instances; that feature is
used rather than inventing a relay:

- the migrated legacy account keeps UnifiedPush `INSTANCE_DEFAULT`, preserving
  the existing distributor registration as far as the connector allows;
- accounts added later use instance `acct-<accountId>`;
- `push_registrations.up_instance` stores the mapping and `FilexPushService`
  routes endpoint/message/unregistered events by instance instead of ignoring
  all non-default instances;
- each account has independent enabled/disabled state, endpoint hash, server
  device id and reauth-required state;
- disabling or removing one account unregisters only that instance. The server
  subscription remains session-only and best-effort, as in ADR-0005.

The polling pipeline remains the always-on baseline. Push messages are only
wake-ups for the owning account's `notif-now-<accountId>` work. No raw push
payload is displayed. The distributor application choice is connector-wide for
the app rather than per-account; what is per-account is the registration
instance, endpoint metadata, server device and unregister lifecycle.

### 9. DocumentsProvider, share target and external surface compatibility

The provider authority remains `${applicationId}.documents` (it is app-owned
and does not need an account component). It exposes one SAF root per signed-in
account:

- root id/document id: `account:<accountId>`;
- title: `filex – <display name or host>`, summary: server URL plus email;
- canonical document id: `pin:<accountId>:<pinId>:<rel>`.

The `rel` grammar and traversal rejection are unchanged. Sync notifications
notify the account-aware children URI.

Backwards compatibility is limited but real: because v0.1 pin ids are preserved
and remain globally unique in the single database, the provider can resolve a
legacy document id `pin:<pinId>:<rel>` as an alias of the migrated account for
open/query/delete. It never returns legacy ids in new listings; rename returns
the canonical id. Legacy *tree* URIs rooted at the single old `pins` root do
not have a multi-root meaning. They are mapped to the legacy account only when
that mapping is unambiguous; otherwise they fail. This compatibility shim is a
migration courtesy, not a public contract, and the release notes must say that
SAF tree access should be re-granted after upgrading.

`ShareTargetActivity` first chooses the target account. With one account it
behaves as today; with several, it opens an account picker defaulting to
`lastShareAccountId` and then the existing folder picker for that account. The
enqueue call stores the chosen account in the transfer row. There is no ambient
"current server" in this flow.

### 10. Navigation and UX model

Server-scoped navigation state is explicit. Planned routes:

```kotlin
Servers                         // home root: all accounts
Storages(accountId)             // storages of one server
Folder(accountId, path, selectedPath?, trashPath?)
PinDetail(accountId, pinId)
Shares(accountId)
Notifications(accountId)
AccountList / AccountDetail(accountId) / AddAccount
```

`Offline` and `Transfers` remain bottom-level aggregate screens, grouped or
labelled by account. Their detail/mutation routes carry the account.

The Files tab hierarchy is `Servers → Storages(account) → Folder(account,path)`.
The server row shows the display name, host, user/email and problem state. The
storage list of the selected server has an account switcher in its top app bar
(on narrow screens a dropdown; on wide screens it may be a nav-rail element).
The switcher:

1. lists every signed-in account with its host/user and auth/problem state;
2. switches by replacing the current server-scoped subtree with the target
   account's last server-scoped location, or `Storages(target)` if none exists;
3. never rewrites or reuses a remote path from another account;
4. offers "Add account" as its last row.

Only the target account's UI location changes. Sync, transfers, polling and push
for all accounts continue unchanged. If there is one account, the hierarchy is
still shown (Servers → storages → files) so adding a second account does not
change the mental model.

Re-auth banners are per account. A banner names the account and opens the auth
flow with `PendingAuth.accountId` set. Signing in with a different `user.id` on
the same server is refused for that account, as in ADR-0002; the person can add
it as a separate account instead.

### 11. Selective sign-out

Signing out account A:

1. marks it signing-out so no new work is enqueued;
2. cancels WorkManager by tag `account:<accountId>` and waits for cancellation
   to be accepted;
3. unregisters only that account's UnifiedPush instance (best effort);
4. deletes the account token and Keystore alias;
5. deletes `filesDir/pins/<accountId>` and `cacheDir/open/<accountId>`;
6. deletes the Room account row, relying on cascades for pins, baselines,
   queues, shares cache and notification state;
7. clears `activeAccountId`/`lastShareAccountId` if they point at it.

Other accounts' mirrors, queues, settings and registrations are untouched. The
server-side API token still has to be revoked in the web UI, as in ADR-0002.
The old wipe-all helper is retained only for a future explicit "reset app"
action, not for ordinary sign-out.

## Alternatives considered

| Alternative | Verdict |
| --- | --- |
| One Room database per account | Rejected. It gives strong deletion isolation, but multiplies schema migration work, makes aggregate Offline/Transfers queries hard, allows pin/transfer ids to collide across databases, complicates AppContainer lifecycle and makes cross-account diagnostics/work querying worse. Composite keys in one database provide the needed isolation with one migration path. |
| Account identity = normalized server URL | Rejected. It cannot represent two users on one server and is brittle when reverse-proxy aliases change. `(serverUrl, userId)` is the uniqueness rule; `AccountId` is the durable local key. |
| Keep one active token and swap it on switching | Rejected. It makes running workers race with UI switching and risks uploading to the wrong server. Every account has an independent credential and connection. |
| Content-addressed shared mirror across accounts | Rejected. It couples independent sync baselines and makes delete/conflict semantics unsafe. Disk duplication is accepted. |
| Break all old SAF URIs without a shim | Accepted only for tree roots if necessary; rejected for document ids because a cheap legacy alias can preserve many existing grants. |

## What breaks, what is deferred

- Legacy SAF tree access may need to be re-granted; document-id aliases are a
  compatibility courtesy only.
- The legacy view cache is cleared during migration. Queued downloads survive as
  rows but may restart partial cache downloads.
- Existing thumbnails may be cold after cache keys gain the account component.
- Notification and share screens are account-scoped in v0.2; a unified bell or
  unified share list across all accounts is deferred.
- Sync interval, Wi-Fi/charging constraints and transfer parallelism remain
  app-global in v0.2. Per-account schedules are deferred.
- Server URL changes are not treated as the same account. The person adds the
  new URL as another account or signs out and re-pins; no server migration
  assistant is planned.
- Live cross-account search, cross-account copy/move and storage deduplication
  are out of scope.
- The diagnostic ring remains device-wide rather than retroactively partitioned
  by account. It is already redacted and bounded; per-account diagnostic
  retention/deletion is deferred. Tokens and push endpoints must never be
  written to it.
- A polished recovery UI for a corrupt legacy v0.1 metadata state is deferred;
  migration must preserve the data and fail visibly rather than discard it.
- UnifiedPush cannot be silently re-registered with filex because registration
  requires a password session. Legacy default-instance mapping is preserved;
  new or rotated registrations still ask for that account's password/TOTP.

## Required tests for implementation

- Room v2→v3 migration with rows in every affected table: keys, ids, cascades,
  indices, high-water marks, bookmarks and schema JSON.
- Migration idempotence and mirror-move conflict cases; no source or
  destination is deleted on failure.
- Two-account isolation: identical remote paths pinned on two accounts have
  separate mirrors, baselines, issues, transfers, shares, notification state and
  sign-out scope.
- DAO negative tests: no lookup may return rows of another account when given
  the same path or server-local id.
- Worker-name tests for every name above, input validation, and legacy-name
  cancellation/requeue.
- DocumentsProvider tests for per-account roots, canonical ids, traversal
  rejection and the legacy alias.
- Notification tests proving bell id `42` on account A does not dedupe or mark
  read bell id `42` on account B.
- JVM integration tests with two disposable filex v0.62.1 servers in T-27.

## Consequences

- Multi-account becomes an explicit data-plane property rather than a UI mode.
  This is the central safety property of the design.
- Migration is more complex than a normal additive Room migration, but it is
  bounded and testable. Pin and transfer ids survive; mirrors and queued work
  survive under the legacy account.
- Some redundancy (`account_id` beside globally unique pin/transfer ids) is
  deliberate. It makes ownership visible, selective deletion reliable and
  external ids unambiguous.
- The compose implementation is intentionally deferred to the task specs, but
  routes, switching semantics and hierarchy are fixed enough that implementers
  cannot invent a second navigation model.


## Owner decisions (2026-12-08)

1. **Sync settings are app-global for v0.2** (interval, Wi-Fi, charging). Per-account schedules are deferred to "Later".
2. **SAF compatibility**: document-id aliases where possible; legacy tree access may need re-granting after upgrade. Accepted as a one-time inconvenience.
3. **Notifications and Shares screens are account-scoped initially** (they follow the active account). Unified cross-account lists are deferred.
