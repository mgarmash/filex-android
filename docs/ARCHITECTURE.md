# Architecture

The binding contracts between modules. Task specs (`docs/tasks/`) refer to the
names here; change a contract only in a PR that updates this file too.
Decisions and their reasons are in `docs/adr/`.

> **Planned v0.2 notice:** the final section of this file,
> "Planned multi-account contract deltas (ADR-0008 — not yet implemented)",
> contains target contracts for T-20…T-27. Until each task implements and
> unmarks its part, the earlier single-account sections remain the description
> of the current tree.

## Modules and packages

```
:core:model   io.github.mgarmash.filex.model
:core:api     io.github.mgarmash.filex.api          (+ .dto, .upload, .auth)
:core:sync    io.github.mgarmash.filex.sync         (+ .plan, .engine, .local, .fake)
:core:data    io.github.mgarmash.filex.data         (+ .db, .repo, .secure, .settings, .syncstore)
:app          io.github.mgarmash.filex              (+ .ui.<feature>, .work, .provider, .notify, .nav)
```

```mermaid
flowchart LR
  app --> data
  app --> api
  app --> sync
  app --> model
  data --> api
  data --> sync
  data --> model
  api --> model
  sync --> model
```

`:core:sync` must not depend on `:core:api` or Android.

## :core:model

```kotlin
/** `storage://rel`, port of filex cliclient/path.go. rel has no leading/trailing '/', never "..". */
data class RemotePath(val storage: String, val rel: String) {
    val isRoot: Boolean
    val name: String            // last segment, "" at root
    fun parent(): RemotePath    // root stays root
    fun child(name: String): RemotePath
    override fun toString(): String   // "storage://" + rel
    companion object { fun parse(raw: String): RemotePath }  // throws IllegalArgumentException
}
enum class EntryType { FILE, DIR }
data class RemoteEntry(
    val path: RemotePath, val type: EntryType, val size: Long,
    val lastModified: Long,      // Unix ms, 0 = unknown
    val nodeId: Long,            // 0 = not catalogued
    val mimeType: String?, val thumbUrl: String?,   // thumbUrl is server-relative, already signed
)
data class ServerInfo(val release: String, val version: String, val chunkSize: Long,
    val maxUploadSize: Long, val shareMaxTtlDays: Int?, val searchEnabled: Boolean)
data class Account(val userId: Long, val email: String, val username: String, val locale: String?)
```

## :core:api — `FilexClient`

Built from `FilexClient.Config(baseUrl, tokenProvider: () -> String?, userAgent,
okHttp: OkHttpClient, debugLogging: Boolean = false, logger: (String) -> Unit = {})`.
`AppContainer` does not cache a long-lived client for repository operations;
repositories construct clients lazily for server operations, so the diagnostics
logging gate below is evaluated for each new client. The transfer
`ServerConnectionFactory` may reuse its connection only while both the server URL
and diagnostics logging state are unchanged; changing the setting rebuilds it for
the next transfer.
`baseUrl` is normalised: scheme required (`https://` added if missing), no
trailing `/`, path prefix kept (a server under `/filex` works).

OkHttp: connect 15 s, read 60 s (per read, so long bodies are fine), write
60 s, no call timeout; HTTP/2 ping interval 30 s; `Authorization: Bearer`
added by an interceptor; `User-Agent: filex-android/<versionName> (Android <release>)`.
A logging interceptor can exist only in debug builds; at runtime it is also
gated by the diagnostics HTTP logging setting, which defaults to off. It
redacts `Authorization`, `Cookie`, `Set-Cookie` and any
`token`/`code`/`verifier`/`password`/push-secret JSON field.

Errors: every non-2xx becomes `FilexApiException(status, code, message, body)`
(`code` = the envelope's `error` or `code` string, `message` = `message`, else
`error`, else the first 200 chars of the body). Network failures stay
`IOException`. `401` → `UnauthorizedException` (subclass).

Result and helper types used by the interface:

```kotlin
data class Listing(val entries: List<RemoteEntry>, val readOnly: Boolean)
sealed interface ChangesResult {
    data class Changed(val cursor: String) : ChangesResult
    data class Unchanged(val cursor: String) : ChangesResult
    data object Unsupported : ChangesResult
}
data class DownloadResult(val bytesWritten: Long)   // bytes of this response body

data class PkceAttempt(val state: String, val verifier: String) {  // .auth
    val challenge: String
    fun loginUrl(baseUrl: String): String
}
```

```kotlin
interface FilexApi {
    // server & auth
    suspend fun health(): Boolean                                  // GET /healthz
    suspend fun capabilities(): ServerInfo                         // GET /api/capabilities
    suspend fun me(): Account                                      // GET /api/auth/me
    suspend fun exchangeDesktopCode(state: String, code: String, verifier: String): String  // token
    suspend fun passwordLogin(login: String, password: String, totp: String?): String       // session token, may throw TotpRequiredException / CaptchaRequiredException
    // browse
    suspend fun storages(): List<String>                           // GET manager?action=index (no path) → storages
    suspend fun list(dir: RemotePath): Listing                     // GET manager?action=index&path= ; 404 → NotFoundException
    suspend fun changes(dir: RemotePath, since: String?): ChangesResult  // {cursor, changed}; 501/no cursor → ChangesResult.Unsupported
    suspend fun mkdir(path: RemotePath)                            // POST ?action=newfolder {path: parent, name}
    suspend fun delete(path: RemotePath)                           // POST ?action=delete {path: parent, items:[{path}]} (server trash)
    // transfer
    suspend fun download(path: RemotePath, expectedSize: Long, offset: Long, sink: (InputStream) -> Unit): DownloadResult
    suspend fun uploadMultipart(dir: RemotePath, name: String, source: UploadSource, expect: String?, progress: (Long) -> Unit): UploadResult
    suspend fun stagedBegin(dir: RemotePath, name: String, size: Long, sha256Hex: String): StagedSession
    suspend fun stagedStatus(id: String): StagedStatus
    suspend fun stagedPut(id: String, source: UploadSource, offset: Long, length: Long, total: Long, progress: (Long) -> Unit): StagedStatus
    suspend fun stagedCommit(id: String, expect: String?): StagedCommit       // 412 → PreconditionFailedException
    suspend fun stagedAbort(id: String)
    suspend fun op(id: Long): OpStatus                                         // GET /api/files/ops/{id}
    // shares
    suspend fun createShare(path: RemotePath, pin: Boolean, expiresAt: Instant?, maxDownloads: Int?): CreatedShare
    suspend fun myShares(activeOnly: Boolean, limit: Int, offset: Int): SharePage   // GET /api/shares
    suspend fun revokeShare(id: Long)                                          // DELETE /api/files/share/{id}
    // notifications
    suspend fun notifications(unreadOnly: Boolean, limit: Int, offset: Int): NotificationPage
    suspend fun unreadCount(): Int
    suspend fun markRead(id: Long)
    suspend fun markAllRead()
    suspend fun pushStatus(session: String): PushStatus                       // uses the given session, not the token
    suspend fun pushSubscribe(session: String, endpoint: String, p256dh: String, auth: String, label: String): Long
}
```

`Uploader` (in `:core:api`, `.upload`) is the high-level upload used by both
transfers and sync: `suspend fun upload(dir, name, source: UploadSource, localId, mtime, expect: String?, bookmarks: UploadBookmarkStore, progress): UploadResult`
(a `File` convenience overload pins the local id to the file path) — files
`< 8 MiB` (or when staged is unsupported) go multipart; larger ones go
staged following filex `cliclient/staged.go`: sha-256 first, bookmark saved
**before** the first chunk, the server's offset is the only resume point,
5 attempts per chunk with status re-check, commit with `expect`, then poll
`op` until `ok` (`failed`/`partial` → error, bookmark kept, commit retryable).

```kotlin
interface UploadBookmarkStore {        // implemented in :core:data (Room), in-memory fake in tests
    suspend fun find(key: String): UploadBookmark?   // key = sha256(baseUrl|remote|localPath)
    suspend fun save(b: UploadBookmark)              // id, remote, localPath, size, mtime, chunkSize, offset, hash
    suspend fun delete(key: String)
}
```

## :core:sync

See ADR-0004 for the rules. Interfaces:

```kotlin
interface RemoteFs {
    suspend fun walk(root: RemotePath, concurrency: Int, progress: (dirs: Int, items: Int) -> Unit): Snapshot  // keys root-relative; NotFound for root → RemoteRootMissing
    suspend fun changes(root: RemotePath, since: String?): ChangesAnswer   // Changed(cursor) | Unchanged(cursor) | Unsupported
    suspend fun mkdir(path: RemotePath)
    suspend fun delete(path: RemotePath)
    suspend fun download(path: RemotePath, size: Long, dest: File, resumeFrom: Long, progress: (Long) -> Unit)
    suspend fun upload(local: File, path: RemotePath, expect: String, progress: (Long) -> Unit): Node?  // null = server did not say; PreconditionFailed on 412
    suspend fun list(dir: RemotePath): Snapshot            // one level, keys are direct-child basenames; for resolvePending
}
interface LocalFs {                                        // JvmLocalFs(root: File) is the real one
    fun walk(): Snapshot
    fun signature(rel: String): String                     // "" absent, "dir", "size:mtime"
    fun file(rel: String): File
    fun tempFileIn(relDir: String): File                   // .filex-part-<random>
    fun install(tmp: File, rel: String, remoteMod: Long)   // fsync + ATOMIC_MOVE + setLastModified
    fun mkdirs(rel: String); fun delete(rel: String); fun exists(): Boolean
    fun sameContent(a: File, b: File): Boolean
}
interface SyncStateStore {
    suspend fun loadBaseline(pinId: Long): Baseline?       // null = never synced (first run)
    suspend fun saveBaseline(pinId: Long, baseline: Baseline)   // full replace, one transaction
    suspend fun loadPinState(pinId: Long): PinSyncState    // cursor, lastFullWalkAt, holding, heldCount
    suspend fun savePinState(pinId: Long, state: PinSyncState)
    suspend fun replaceIssues(pinId: Long, issues: List<SyncIssue>)
}
class SyncEngine(remote: RemoteFs, local: LocalFs, store: SyncStateStore, clock: Clock, zone: ZoneId,
                 transfers: Int = 3, listeners: SyncListener) {
    suspend fun run(pin: PinSpec, mode: RunMode /* SCHEDULED | MANUAL */): RunResult
}
```

Supporting value types in `:core:sync`:

```kotlin
sealed interface ChangesAnswer {
    data class Changed(val cursor: String?) : ChangesAnswer
    data class Unchanged(val cursor: String?) : ChangesAnswer
    data object Unsupported : ChangesAnswer
}
data class PinSyncState(val cursor: String? = null, val lastFullWalkAt: Long = 0,
    val holding: Boolean = false, val heldCount: Int = 0)
data class PinSpec(val id: Long, val remoteRoot: String, val isFile: Boolean)  // remoteRoot parses as RemotePath
enum class RunStatus { SUCCESS, IN_STEP, HOLDING, ERROR, REMOTE_MISSING, LOCAL_MISSING, AUTH_REQUIRED }
data class RunResult(
    val planned: Int, val applied: Int, val uploaded: Int, val downloaded: Int,
    val removedHere: Int, val removedServer: Int, val conflicts: Int, val identical: Int,
    val held: Int, val failed: Int, val durationMs: Long,
    val status: RunStatus, val issues: List<SyncIssue>,
)
enum class SyncIssueKind { CONFLICT_COPY, MIXED, NAME_TOO_LONG, FAILED }
data class SyncIssue(val rel: String, val kind: SyncIssueKind, val detail: String, val createdAt: Long)
enum class SyncPhase { INVENTORY, PLAN, MKDIRS, TRANSFERS, CLEANUP, SETTLING }
interface SyncListener {
    fun onPhase(phase: SyncPhase, done: Int, total: Int, bytesDone: Long, bytesTotal: Long)
    fun onIssue(issue: SyncIssue)
}
```

## :core:data — Room schema v2 (`FilexDatabase`, migrated from v1)

| Table | Columns (PK first) | Notes |
| --- | --- | --- |
| `remote_entries` | `path` TEXT PK (`storage://rel`), `parent` TEXT (indexed), `name`, `type`, `size`, `last_modified`, `node_id`, `mime`, `thumb_url`, `fetched_at` | folder cache, replaced per `parent` |
| `folder_fetches` | `parent` PK, `fetched_at`, `read_only` | when a folder was last listed |
| `pins` | `id` PK auto, `remote_path` UNIQUE, `kind` (FILE/DIR), `created_at`, `status`, `status_detail`, `last_success_at`, `last_run_json`, `cursor`, `last_full_walk_at`, `holding`, `held_count`, `local_bytes`, `has_baseline` (false until the first baseline save) | |
| `baseline` | (`pin_id`, `rel`) PK, `local_sig`, `remote_sig`, `is_dir` | FK pins ON DELETE CASCADE |
| `sync_issues` | `id` PK, `pin_id` FK, `rel`, `kind` (CONFLICT_COPY/MIXED/NAME_TOO_LONG/FAILED), `detail`, `created_at` | |
| `transfers` | `id` PK, `direction` (UP/DOWN), `remote_path`, `local_uri` (content:// or file path), `display_name`, `size`, `bytes_done`, `state` (QUEUED/RUNNING/DONE/FAILED/CANCELLED), `error`, `created_at`, `updated_at`, `work_id`, `purpose` (USER/OPEN/SAVE_AS/SHARE), `mime`, `remote_sig`, `expect` | user transfers only; sync has its own progress. `remote_sig` (`size:lastModified`) guards partial-download resume; `expect` is the conditional upload precondition |
| `upload_bookmarks` | `key` PK, `upload_id`, `remote`, `local_path`, `size`, `mtime`, `chunk_size`, `offset`, `hash`, `created_at` | `UploadBookmarkStore` |
| `shares_cache` | `id` PK, `token`, `url`, `remote_path`, `has_pin`, `expires_at`, `max_downloads`, `download_count`, `state`, `created_at` | refreshed from `/api/shares` |
| `notif_state` | `id` PK = 1, `last_seen_id`, `last_poll_at` | |
| `shown_notifications` | `id` PK (server row id), `shown_at` | dedupe, pruned after 7 days |
| `log_events` | `id` PK, `at`, `level`, `tag`, `message` | ring buffer, last 2 000 rows, already redacted |

Schemas exported to `core/data/schemas/`; every schema change ships a
migration and a migration test.

Other `:core:data` pieces: `TokenStore` (ADR-0002), `SettingsStore`
(DataStore: sync interval, wifiOnly, chargingOnly, transfers, notification
category toggles, UnifiedPush registration (`enabled`, distributor, endpoint hash,
device id, registered-at, reauth-required), view-cache limit, theme,
diagnostics HTTP logging (default off), sync-update completion notifications (default off), pending auth attempt, cached
ServerInfo/Account), repositories: `AccountRepository`, `BrowseRepository`,
`PinRepository`, `TransferRepository`, `ShareRepository`,
`NotificationRepository`, `DiagnosticsRepository` (writes redacted text reports
to `cacheDir/diag/`); `AppLog` (redacting logger backed by `log_events`);
`RoomSyncStateStore`, `RoomUploadBookmarkStore` (implements `UploadBookmarkStore`),
`ApiRemoteFs` (implements `RemoteFs` over `FilexClient` + `Uploader`), and
`SyncRunner`.

`TransferRepository` is the durable user-transfer facade: `enqueueDownload(entry, purpose, destinationUri?)`,
`enqueueUpload(dir, uri, displayName, decision, replacedSignature?)`, `cancel(id)`,
`retry(id)`, `observeQueue()` and `clearFinished()`. Rows are enqueued before
WorkManager starts; upload collision choices are collected by the caller and
stored as `expect` (`none` for keep-both, the listed `remote_sig` for replace).

`SyncRunner` runs one pin with its mirror under
`filesDir/pins/<storage>/<path>` (for a file pin, the parent directory is the
engine root), writes `SYNCING` before the pass and the terminal `RunStatus`
afterwards (`SUCCESS`/`IN_STEP` become `IDLE`), stores the first failure detail
in `status_detail`, preserves the previous `last_success_at` on failures, and
writes `last_run_json` with the pass counters (`planned`, `applied`,
`uploaded`, `downloaded`, `removedHere`, `removedServer`, `conflicts`,
`identical`, `held`, `failed`, `durationMs`, `status`).


`PinRepository` is the offline-pin facade. It implements the ADR-0003 pin
rules (`pin(entry)`, including parent coverage no-ops and child absorption;
`unpin(pinId, discardLocalChanges)` with a dry-run planner decision),
`observePins()`, `observePin(pinId)`, `availability(path)`,
`localFile(path)`, `localChildren(path)` for offline browsing, hold/queue
helpers, and `localBytes` recomputation. Availability values are
`OFFLINE/PARTIAL/SYNCING/ONLINE/ISSUE`; offline availability requires a
baseline row whose local signature still matches the mirror file.

`BrowseRepository` is the offline-first browsing contract. The storage list is
cached in the pseudo-parent `""` (`BrowseRepository.STORAGES_PARENT`); real
folders use their canonical `storage://rel` string. Room rows are mapped to
`:core:model` entries off the main thread. Refresh errors never clear cached
rows and are exposed both as the refresh result and in the observed state.

```kotlin
enum class RefreshError { OFFLINE, NOT_FOUND, FORBIDDEN, SERVER }
sealed interface RefreshResult {
    data object Success : RefreshResult
    data class Failure(val error: RefreshError) : RefreshResult
}
data class FolderState(
    val entries: List<RemoteEntry>,
    val fetchedAt: Long?,
    val readOnly: Boolean,
    val refreshError: RefreshError?,
)

class BrowseRepository {
    fun observeFolder(path: String): Flow<FolderState>
    suspend fun refresh(path: String): RefreshResult
    suspend fun createFolder(parentPath: String, name: String): RefreshResult
    suspend fun delete(path: String): RefreshResult
}

enum class BrowseSortField { NAME, MODIFIED, SIZE }
enum class BrowseSortDirection { ASCENDING, DESCENDING }
data class BrowseSort(val field: BrowseSortField, val direction: BrowseSortDirection)
```

`SettingsStore.browseSort` persists one app-wide `BrowseSort` through
`setBrowseSort`.

## :app

- `FilexApp : Application` builds `AppContainer` (OkHttpClient, FilexClient
  factory, database, stores, repositories, WorkManager facade, notifier).
- Single `MainActivity` (Compose, edge-to-edge). `AuthCallbackActivity` for
  `filex://auth`. `ShareTargetActivity` for inbound `ACTION_SEND`/`SEND_MULTIPLE`.
  `OpenFileActivity` is the non-exported open-file trampoline: it re-checks the
  cached/pinned file at open time, resolves the MIME type, starts the external
  viewer/editor/share sheet, and owns the no-handler share/save fallback.
  `OpenFileMimeTypes` is the single MIME/extension resolver and file-family
  classifier; `OpenFileIntents` builds the FileProvider-backed external intents
  and the internal trampoline intent.
- Navigation (type-safe routes): `Onboarding`, `Storages`,
  `Folder(path: String, selectedPath: String? = null, trashPath: String? = null)`,
  `Offline`, `PinDetail(id)`, `Transfers`, `Shares`, `Notifications`,
  `Settings`, `NotificationSettings`, `Diagnostics`, `Licenses`, `About`,
  `More`, `Account`. The optional fields are used only by notification deep
  links. Bottom bar:
  Files · Offline · Transfers · More.
- Deep links (internal, from notifications): intent extras on `MainActivity`
  `nav_target_kind`, `nav_storage`, `nav_path`, `nav_share`, `notif_id`,
  `nav_open_notification_settings` (instant-push re-authentication), `nav_pin_id`
  (sync notifications open pin details).
- Workers (`.work`): `SyncAllWorker` (periodic fan-out), `SyncPinWorker` (unique
  `sync-<pinId>`, one pin per run, `KEEP` unless replacing an idle stale request;
  retry on I/O/remote failures and failure plus re-auth state on auth failures),
  `TransferWorker` (unique `transfer-<id>`),
  `NotificationPollWorker` (periodic + one-time `notif-now`),
  `CacheSweepWorker` (daily).
- Foreground notifications: channel `progress` (low importance),
  `foregroundServiceType="dataSync"` declared on WorkManager's
  `SystemForegroundService` in the manifest with
  `FOREGROUND_SERVICE_DATA_SYNC` permission; `POST_NOTIFICATIONS` requested on
  Android 13+ when the user first starts a transfer (or from later settings/pin
  flows), never at launch.
- Providers: `FileProvider` (`${applicationId}.files`, paths `cache/diag/` for
  exported diagnostics plus `pins/` and `cache/open/` for transfer/viewer files),
  `PinsDocumentsProvider` (`${applicationId}.documents`). The DocumentsProvider
  exposes one signed-in server root whose virtual root document is `pins`;
  pin documents are `pin:<pinId>:<rel>` (`rel` empty for a folder-pin root and
  the basename for a file pin). It lists only baseline-matching working-copy
  entries plus local-only additions, opens files directly from the pin mirror,
  and schedules the pin's debounced sync after writable closes and after
  create/delete/rename of entries below a folder pin. Pin roots themselves are
  structural sync roots and are not mutable through SAF. `SyncPinExecutor`
  notifies the pin's children URI after every attempted run.
- Notification channels: `progress`, `incoming`, `comments`, `problems`,
  `shares`, `activity`, `server`, `sync`, `transfers` (ADR-0005).
- `Notifier` (`.notify`) is the single Android-notification surface for server
  bell rows and local transfer/sync completion events. `NotificationRepository.poll()`
  returns categorized rows to show and `Notifier.notifyBell(rows)` posts them;
  deep links use the extras listed above and `NotificationDeepLinkRouter`.
  `TransferNotifier` only builds the specialized foreground progress and
  open/share-ready notifications needed by transfer workers.
- Browse transfer entry points: file rows open directly, the file details sheet
  wires Open in another app, Share content (`ACTION_SEND` through FileProvider)
  and Save to device (`ACTION_CREATE_DOCUMENT` + SAVE_AS), and the writable-folder FAB wires
  multi-file `ACTION_OPEN_DOCUMENT` uploads with replace/keep-both/cancel
  collision prompts. `ShareTargetActivity` provides the share-sheet folder
  picker and enqueues into the chosen writable folder.
- UnifiedPush (`.push`): `FilexPushService` is the non-exported connector
  `PushService`. `UnifiedPushController` owns the optional registration state
  machine; it keeps the password-login session only in memory, stores only the
  registration metadata listed above, treats every push message as a wake-up for
  the one-time `notif-now` worker, and never displays the raw push payload. An
  endpoint rotation without an in-memory session posts the re-enable
  notification that opens notification settings. Turning the feature off and
  signing out call connector `unregister`; the server-side device is not deleted
  because no session is retained.

## Planned multi-account contract deltas (ADR-0008 — not yet implemented)

Everything in this section is **planned, not yet implemented**. It is the
binding target for T-20…T-27. The earlier sections still describe the current
single-account implementation. When a task implements one of these contracts,
it updates the corresponding earlier section and removes the relevant planned
marking in the same PR. ADR-0008 is the rationale and migration authority.

### Account identity and connection ownership

`:core:model` gains:

```kotlin
@JvmInline
value class AccountId(val value: String) {
    init {
        require(value.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")))
    }
}

val LEGACY_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000001")

data class ServerAccount(
    val id: AccountId,
    val serverUrl: String,
    val userId: Long,
    val email: String,
    val username: String,
    val locale: String?,
    val displayName: String?,
    val serverInfo: ServerInfo?,
    val serverInfoFetchedAt: Long?,
    val createdAt: Long,
    val lastUsedAt: Long,
)
```

`serverUrl` is always `FilexClient.normalizeBaseUrl` output. The database
uniqueness rule is `(server_url, user_id)`. `AccountId` is the only durable
identity passed across module boundaries; UI-active state is never a substitute.

The single-current `ServerConnectionProvider.current()` contract is replaced
by:

```kotlin
interface AccountConnectionProvider {
    suspend fun connection(accountId: AccountId): ServerConnection?
    suspend fun evict(accountId: AccountId)
}
```

Implementations cache by `(accountId, normalizedServerUrl, diagnosticsLogging)`.
A connection captures the token provider for exactly one account at client
construction. `FilexClient.Config` gains a per-client unauthorized hook (or an
equivalent explicitly account-tagged interceptor) so a 401 can mutate only the
owning account's auth state.

### Planned Room schema v3

| Table | Planned columns/keys | Migration rule |
| --- | --- | --- |
| `accounts` | `id` TEXT PK, `server_url`, `user_id`, `email`, `username`, `locale`, `display_name`, `server_info_json`, `server_info_fetched_at`, `created_at`, `last_used_at`; `UNIQUE(server_url, user_id)` | insert `LEGACY_ACCOUNT_ID` placeholder, then fill from legacy DataStore |
| `push_registrations` | `account_id` PK/FK, `enabled`, `distributor`, `endpoint_hash`, `device_id`, `registered_at`, `reauth_required`, `up_instance` | copy legacy UnifiedPush DataStore metadata for the legacy account |
| `remote_entries` | `(account_id, path)` PK, existing columns; index `(account_id, parent)` | copy with legacy account id |
| `folder_fetches` | `(account_id, parent)` PK, existing columns | copy with legacy account id |
| `pins` | `id` PK auto (preserved), `account_id` FK, existing columns; `UNIQUE(account_id, remote_path)`; `UNIQUE(account_id, id)` | copy with ids and legacy account id |
| `baseline` | `(account_id, pin_id, rel)` PK, existing signatures; composite FK `(account_id, pin_id)` → `pins(account_id, id)` | copy with legacy account id |
| `sync_issues` | `id` PK auto (preserved), composite FK `(account_id, pin_id)` → `pins(account_id, id)`, existing columns | copy with legacy account id |
| `transfers` | `id` PK auto (preserved), `account_id` FK, existing columns; index `(account_id, state)` | copy with ids and legacy account id |
| `upload_bookmarks` | `(account_id, key)` PK, existing columns | copy unchanged keys with legacy account id |
| `shares_cache` | `(account_id, id)` PK, existing columns | copy with legacy account id |
| `notif_state` | `account_id` PK/FK, `last_seen_id`, `last_poll_at` | copy singleton row |
| `shown_notifications` | `(account_id, id)` PK, `shown_at` | copy rows |
| `log_events` | unchanged | unchanged, global redacted diagnostics |

Every account-owned row has `account_id REFERENCES accounts(id) ON DELETE
CASCADE`. `pins.id` and `transfers.id` remain globally unique in the one
database, but public ids and worker names still include the account. DAOs that
read or write scoped rows require `AccountId`; only explicitly aggregate UI
queries may omit it, and they must be read-only.

Migration is `MIGRATION_2_3` plus startup `AccountMigrationManager` as fixed
by ADR-0008. Upload bookmark digest input remains
`sha256(baseUrl|remote|localId)` so legacy staged uploads remain resumable.

### TokenStore and SettingsStore deltas

`TokenStore` target contract:

```kotlin
class TokenStore {
    suspend fun save(accountId: AccountId, token: String)
    suspend fun read(accountId: AccountId): String?
    suspend fun clear(accountId: AccountId)
}
```

Each account uses AndroidKeyStore alias `filex_token_<accountId>` and separate
ciphertext/IV entries. There is no unscoped token API after T-21.

`SettingsStore` remains app-global for sync interval/network/charging,
transfer parallelism, browse sort, cache limit, notification category toggles,
theme, diagnostics logging and onboarding state. It gains:

```kotlin
val activeAccountId: Flow<AccountId?>
val lastShareAccountId: Flow<AccountId?>
suspend fun setActiveAccount(accountId: AccountId?)
suspend fun setLastShareAccount(accountId: AccountId?)
```

`PendingAuth` gains `accountId: AccountId?`; null means add-account, non-null
means re-authenticate that account. Server URL, wire profile, capabilities and
push registration are per-account Room state, not settings. Legacy settings
keys exist only as migration inputs until `AccountMigrationManager` completes.

`AccountRepository` becomes the account directory/auth facade. Minimum target
operations:

```kotlin
fun observeAccounts(): Flow<List<ServerAccount>>
fun observeActiveAccount(): Flow<ServerAccount?>
fun observeAuthState(accountId: AccountId): Flow<AuthState>
suspend fun selectActive(accountId: AccountId)
suspend fun beginAddAccount(serverUrl: String): PendingAuth
suspend fun beginReauthenticate(accountId: AccountId): PendingAuth
suspend fun rename(accountId: AccountId, displayName: String?)
suspend fun markUnauthorized(accountId: AccountId)
suspend fun signOut(accountId: AccountId)
```

Exact implementation may add return types/error results, but may not remove
the account parameter or collapse state back to one global account.

### Repository and sync-store target signatures

Repository methods that perform server calls or mutate account-owned state
include the account explicitly. Planned minimum deltas:

```kotlin
class BrowseRepository {
    fun observeFolder(accountId: AccountId, path: String): Flow<FolderState>
    suspend fun refresh(accountId: AccountId, path: String): RefreshResult
    suspend fun createFolder(accountId: AccountId, parentPath: String, name: String): RefreshResult
    suspend fun delete(accountId: AccountId, path: String): RefreshResult
}

class PinRepository {
    suspend fun pin(accountId: AccountId, entry: RemoteEntry): PinResult
    suspend fun unpin(accountId: AccountId, pinId: Long, discardLocalChanges: Boolean): UnpinResult
    fun observePins(accountId: AccountId): Flow<List<PinRow>>
    fun observeAllPins(): Flow<List<PinRow>>                 // aggregate read-only UI
    fun observePin(accountId: AccountId, pinId: Long): Flow<PinRow?>
    suspend fun exactPin(accountId: AccountId, path: String): PinRow?
    suspend fun coveringPin(accountId: AccountId, path: String): PinRow?
    fun availability(accountId: AccountId, path: String): Flow<Availability>
    suspend fun localFile(accountId: AccountId, path: String): File?
    suspend fun localChildren(accountId: AccountId, path: String): List<RemoteEntry>?
}

class TransferRepository {
    suspend fun enqueueDownload(accountId: AccountId, entry: RemoteEntry, purpose: TransferPurpose, destinationUri: String? = null): Long
    suspend fun enqueueUpload(accountId: AccountId, dir: RemotePath, uri: Uri, displayName: String, decision: UploadCollisionDecision, replacedSignature: String? = null): Long?
    suspend fun cancel(accountId: AccountId, id: Long)
    suspend fun retry(accountId: AccountId, id: Long)
    fun observeQueue(): Flow<List<TransferRow>>              // aggregate read-only UI
}
```

Share and notification repositories follow the same rule for refresh,
creation/revocation and mark-read. `PinSpec` gains `accountId`; the shared
`SyncStateStore` baseline/state/issue methods gain `accountId` alongside
`pinId` even though pin ids remain globally unique. This redundancy is a
safety contract, not an efficiency mistake.

### Disk-layout and cache deltas

Pinned mirror root:

```
filesDir/pins/<accountId>/<storage>/<path…>
```

File-pin behavior is unchanged except for the account component: the parent
directory is the sync-engine root. View cache root:

```
cacheDir/open/<accountId>/<sha1(remotePath)>/<originalName>
```

The v0.1 unscoped view cache is evictable legacy data. Migration rewrites
unfinished managed-cache download rows to the scoped location and may restart
their partial bytes. Thumbnail cache keys include `accountId` even when the
thumbnail URL is absolute.

### Worker identity deltas

Planned unique names and tags:

| Work | Unique name | Tags |
| --- | --- | --- |
| periodic account sync fan-out | `sync-account-<accountId>` | `account:<accountId>`, `sync-account` |
| one pin | `sync-<accountId>-<pinId>` | `account:<accountId>`, `sync-pin` |
| one transfer | `transfer-<accountId>-<transferId>` | `account:<accountId>`, `transfers` |
| notification periodic | `notif-poll-<accountId>` | `account:<accountId>`, `notif-poll` |
| notification immediate | `notif-now-<accountId>` | `account:<accountId>`, `notif-poll` |
| cache sweep | unchanged global name | no account |

Workers receive account id in input data and verify it against the durable row
before executing. Legacy v0.1 names (`sync-all`, `sync-<pinId>`,
`transfer-<id>`, `notif-poll`, `notif-now`) are migration inputs only: cancel
and requeue unfinished work once, idempotently. Selective sign-out cancels by
tag `account:<accountId>` and never calls `cancelAllWork()`.

### Notification and UnifiedPush deltas

`push_registrations.up_instance` is `INSTANCE_DEFAULT` for the migrated legacy
account and `acct-<accountId>` for accounts registered later.
`FilexPushService` routes endpoint/message/unregistered events by instance to
the account row. Push remains a wake-up only; it schedules
`notif-now-<accountId>` and never displays payload content.

Android notification tags and pending-intent identity include the account id.
Deep links gain `nav_account_id`. Legacy links without it may route to the
migrated legacy account only under the fallback rule in ADR-0008.

### DocumentsProvider and external-surface deltas

Provider authority remains `${applicationId}.documents`. Planned ids:

```text
root/document id for account:      account:<accountId>
canonical pin document id:         pin:<accountId>:<pinId>:<rel>
legacy compatibility input only:   pin:<pinId>:<rel>
```

New listings never emit legacy ids. Legacy input resolves only when the
preserved pin id is globally unambiguous. Root title is
`filex – <display name or host>`; summary is server URL plus user/email. The
relative-path grammar, traversal rejection and immutable pin-root rule are
unchanged.

`ShareTargetActivity` chooses an account before choosing a folder. It uses
`lastShareAccountId` only as a picker default, not as hidden execution state.

### Navigation deltas

Planned type-safe routes:

```kotlin
@Serializable data object Servers
@Serializable data class Storages(val accountId: String)
@Serializable data class Folder(
    val accountId: String,
    val path: String,
    val selectedPath: String? = null,
    val trashPath: String? = null,
)
@Serializable data class PinDetail(val accountId: String, val pinId: Long)
@Serializable data class Shares(val accountId: String)
@Serializable data class Notifications(val accountId: String)
@Serializable data object AccountList
@Serializable data class AccountDetail(val accountId: String)
@Serializable data object AddAccount
```

`Offline` and `Transfers` remain aggregate bottom-level screens. The Files tab
hierarchy is always `Servers → Storages(accountId) → Folder(accountId,path)`.
The account switcher replaces the current server-scoped subtree with the
target account's remembered location or storage list. It never reuses a remote
path across accounts and never schedules/cancels background work.

### Selective sign-out contract

`signOut(accountId)` performs only the account-scoped sequence in ADR-0008:
block new enqueueing, cancel `account:<accountId>` work, unregister that UP
instance, clear that token/alias, delete only
`filesDir/pins/<accountId>` and `cacheDir/open/<accountId>`, delete the account
row (cascading owned rows), then clear active/share defaults if needed.
`Wipe.wipeAll` must not be used for ordinary sign-out.
