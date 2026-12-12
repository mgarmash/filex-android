# Architecture

The binding contracts between modules. GitHub issues refer to the names
here; change a contract only in a PR that updates this file too.
Decisions and their reasons are in `docs/adr/`.

> **v0.2 multi-account status:** T-20…T-27 are implemented. The earlier
> sections describe the current tree; the final multi-account section records
> the ADR-0008 ownership and isolation contracts now enforced by schema,
> repositories, workers, notifications, DocumentsProvider, sign-out and the
> two-server integration suite.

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

@JvmInline
value class AccountId(val value: String)  // lowercase UUID format, validated
val LEGACY_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000001")
data class ServerAccount(
    val id: AccountId, val serverUrl: String, val userId: Long,
    val email: String, val username: String, val locale: String?,
    val displayName: String?, val serverInfo: ServerInfo?,
    val serverInfoFetchedAt: Long?, val createdAt: Long, val lastUsedAt: Long,
)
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

## :core:data — Room schema v4 (`FilexDatabase`, migrated from v1/v2/v3)

| Table | Columns (PK first) | Notes |
| --- | --- | --- |
| `accounts` | `id` TEXT PK, `server_url`, `user_id`, `email`, `username`, `locale`, `display_name`, `server_info_json`, `server_info_fetched_at`, `created_at`, `last_used_at` | `UNIQUE(server_url, user_id)`; normalized server URL and cached capabilities |
| `push_registrations` | `account_id` PK/FK, `enabled`, `distributor`, `endpoint_hash`, `device_id`, `registered_at`, `reauth_required`, `up_instance` | per-account UnifiedPush metadata |
| `remote_entries` | (`account_id`, `path`) PK (`storage://rel`), `parent`, `name`, `type`, `size`, `last_modified`, `node_id`, `mime`, `thumb_url`, `fetched_at` | folder cache, replaced per `(account_id, parent)`; index `(account_id, parent)` |
| `folder_fetches` | (`account_id`, `parent`) PK, `fetched_at`, `read_only` | when an account folder was last listed |
| `pins` | `id` PK auto, `account_id` FK, `remote_path`, `kind` (FILE/DIR), `offline_enabled`, `created_at`, `status`, `status_detail`, `last_success_at`, `last_run_json`, `cursor`, `last_full_walk_at`, `holding`, `held_count`, `local_bytes`, `has_baseline` (false until the first baseline save) | `UNIQUE(account_id, remote_path)` and `UNIQUE(account_id, id)` |
| `baseline` | (`account_id`, `pin_id`, `rel`) PK, `local_sig`, `remote_sig`, `is_dir` | composite FK `(account_id, pin_id)` → pins ON DELETE CASCADE |
| `sync_issues` | `id` PK, `account_id`, `pin_id`, `rel`, `kind` (CONFLICT_COPY/MIXED/NAME_TOO_LONG/FAILED), `detail`, `created_at` | composite FK `(account_id, pin_id)` → pins ON DELETE CASCADE |
| `transfers` | `id` PK, `account_id` FK, `direction` (UP/DOWN), `remote_path`, `local_uri` (content:// or file path), `display_name`, `size`, `bytes_done`, `state` (QUEUED/RUNNING/DONE/FAILED/CANCELLED), `error`, `created_at`, `updated_at`, `work_id`, `purpose` (USER/OPEN/SAVE_AS/SHARE), `mime`, `remote_sig`, `expect` | user transfers only; sync has its own progress. Index `(account_id, state)`. `remote_sig` (`size:lastModified`) guards partial-download resume; `expect` is the conditional upload precondition |
| `upload_bookmarks` | (`account_id`, `key`) PK, `upload_id`, `remote`, `local_path`, `size`, `mtime`, `chunk_size`, `offset`, `hash`, `created_at` | `UploadBookmarkStore`; digest input remains `sha256(baseUrl|remote|localId)` |
| `shares_cache` | (`account_id`, `id`) PK, `token`, `url`, `remote_path`, `has_pin`, `expires_at`, `max_downloads`, `download_count`, `state`, `created_at` | refreshed from `/api/shares`; server-local ids are account-scoped |
| `notif_state` | `account_id` PK/FK, `last_seen_id`, `last_poll_at` | one high-water mark per account |
| `shown_notifications` | (`account_id`, `id`) PK (server row id), `shown_at` | dedupe, pruned after 7 days |
| `log_events` | `id` PK, `at`, `level`, `tag`, `message` | ring buffer, last 2 000 rows, already redacted |

Schemas exported to `core/data/schemas/`; every schema change ships a
migration and a migration test. `MIGRATION_2_3` rebuilds v0.1 account-owned
tables under `LEGACY_ACCOUNT_ID`, preserving pin/transfer ids, timestamps,
cursors, baselines, bookmark keys and notification state. `MIGRATION_3_4` adds
`pins.offline_enabled` with default true, so every existing pin becomes an
offline-enabled favorite atomically without moving mirrors, baselines, cursors
or ledger state. Startup
`AccountMigrationManager` fills the legacy account from legacy DataStore inputs,
re-encrypts the legacy token, migrates push metadata and pin mirrors, rewrites
unfinished managed view-cache downloads to `cacheDir/open/<accountId>/<sha1(remotePath)>/<name>`,
and journals completion/cleanup separately so reruns are idempotent.

Other `:core:data` pieces: account-scoped `TokenStore` (`save/read/clear` all
take `AccountId`; AndroidKeyStore alias `filex_token_<accountId>`), `SettingsStore`
(DataStore: sync interval, wifiOnly, chargingOnly, transfers, notification
category toggles, view-cache limit, theme, diagnostics HTTP logging (default off),
sync-update completion notifications (default off), app-update unmetered-only
preference (default on), app-update background-check opt-out (checks default on),
last-notified app-update version, downloaded-update metadata, persistent downloaded-update
verification-failure status, pending auth attempt and the account-migration
journal). Legacy server URL/profile/server-info/UnifiedPush
settings keys are migration inputs only and are cleaned after startup migration;
the durable copies live in `accounts` and `push_registrations`. Repositories: `AccountRepository`, `BrowseRepository`,
`PinRepository`, `TransferRepository`, `ShareRepository`,
`NotificationRepository`, `DiagnosticsRepository` (writes redacted text reports
to `cacheDir/diag/`); `AppLog` (redacting logger backed by `log_events`);
`RoomSyncStateStore`, `RoomUploadBookmarkStore` (implements `UploadBookmarkStore`),
`ApiRemoteFs` (implements `RemoteFs` over `FilexClient` + `Uploader`), and
`SyncRunner`.

`TransferRepository` is the durable user-transfer facade. Mutations take an
explicit `AccountId`: `enqueueDownload(accountId, entry, purpose, destinationUri?)`,
`enqueueUpload(accountId, dir, uri, displayName, decision, replacedSignature?)`,
`cancel(accountId, id)`, `retry(accountId, id)` and `clearFinished(accountId)`.
`observeQueue()` is an intentional device-wide read-only aggregate for the
transfers screen. Rows are enqueued before
WorkManager starts; upload collision choices are collected by the caller and
stored as `expect` (`none` for keep-both, the listed `remote_sig` for replace).

`SyncRunner` runs one pin with its mirror under
`filesDir/pins/<accountId>/<storage>/<path>` (for a file pin, the parent directory is the
engine root), writes `SYNCING` before the pass and the terminal `RunStatus`
afterwards (`SUCCESS`/`IN_STEP` become `IDLE`), stores the first failure detail
in `status_detail`, preserves the previous `last_success_at` on failures, and
writes `last_run_json` with the pass counters (`planned`, `applied`,
`uploaded`, `downloaded`, `removedHere`, `removedServer`, `conflicts`,
`identical`, `held`, `failed`, `durationMs`, `status`).


`PinRepository` is the favorite/offline facade (ADR-0009). Internally a
favorite is the account-scoped pin row: plain favorites have
`offline_enabled = false`, while offline-enabled favorites are the ADR-0003
pins. It implements lightweight `favorite(accountId, entry)` creation,
`pin/enableOffline` transitions (including parent coverage no-ops and child
absorption that demotes absorbed children to plain favorites), and
`disableOffline/unpin` transitions with the dry-run planner decision.
Plain favorites are excluded from sync fan-out, coverage, mirror lookup,
DocumentsProvider roots and freshness/availability state. The facade also has
`observePins(accountId)`, `observeAllPins()`, `observePin(accountId, pinId)`,
`availability(accountId, path)`, `localFile(accountId, path)`,
`localChildren(accountId, path)` for offline browsing, hold/queue helpers, and
`localBytes` recomputation. Availability values are
`OFFLINE/PARTIAL/SYNCING/ONLINE/ISSUE`; offline availability requires an
offline-enabled covering row and a baseline row whose local signature still
matches the mirror file.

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
    fun observeFolder(accountId: AccountId, path: String): Flow<FolderState>
    suspend fun refresh(accountId: AccountId, path: String): RefreshResult
    suspend fun createFolder(accountId: AccountId, parentPath: String, name: String): RefreshResult
    suspend fun delete(accountId: AccountId, path: String): RefreshResult
}

enum class BrowseSortField { NAME, MODIFIED, SIZE }
enum class BrowseSortDirection { ASCENDING, DESCENDING }
data class BrowseSort(val field: BrowseSortField, val direction: BrowseSortDirection)
```

`SettingsStore.browseSort` persists one app-wide `BrowseSort` through
`setBrowseSort`.

## :app

- `FilexApp : Application` builds `AppContainer` (OkHttpClient, FilexClient
  factory, database, stores, repositories, WorkManager facade, notifier,
  GitHub release updater pieces).
- Single `MainActivity` (Compose, edge-to-edge). `AuthCallbackActivity` for
  `filex://auth`. `ShareTargetActivity` for inbound `ACTION_SEND`/`SEND_MULTIPLE`.
  `OpenFileActivity` is the non-exported external-open trampoline: it re-checks
  the cached/pinned file at open time, resolves the MIME type, starts the external
  viewer/editor/share sheet, and owns the no-handler share/save fallback.
  `OpenFileMimeTypes` is the single MIME/extension resolver and file-family
  classifier; `OpenFileIntents` builds the FileProvider-backed external intents,
  the external trampoline intent and the internal preview deep-link intent.
  `OpenFilePaths` is the shared canonical cache/pin path guard used both by the
  external trampoline and by preview loading. `InAppOpenRouting` is the shared
  family-level router for plain view opens: audio/video chooses the Media3
  player surface, previewable files choose the read-only preview surface, and
  other families keep the external path. `FilePreviewSupport` classifies the
  local preview surface: `IMAGE` files use the image viewer, `MARKDOWN` files
  use rendered Markdown with a raw-source toggle, `PDF` files use a read-only
  viewer built on the platform `PdfRenderer` (lazy fit-width pages and a page indicator; no
  annotations or forms), and `CODE` plus text-like `TEXT_DOCUMENT`/CSV/TSV rows
  use the monospace text viewer. Office, archive, APK and unknown types have no
  in-app surface and remain external-only. In-app caps are 2 MiB for
  text/Markdown, 25 MiB for images and 64 MiB for PDFs; PDFs are additionally
  limited to 300 pages once the document is opened. Overlarge supported files
  show a fallback screen whose primary action is external open, and invalid or
  overlong PDFs keep the same external fallback. External open and share remain
  available in every preview's overflow menu.
- Navigation (type-safe routes): `Onboarding(reauth: Boolean = false, accountId: String? = null)`,
  `Servers`, `Storages(accountId)`,
  `Folder(accountId, path, selectedPath: String? = null, trashPath: String? = null)`,
  `FilePreview(filePath, mimeType: String? = null)`,
  `Favorites`, `PinDetail(accountId, id)`, `Transfers`, `Shares(accountId)`,
  `MediaViewer(accountId, path, mimeType: String? = null, size: Long = 0, lastModified: Long = 0)`,
  `Notifications(accountId)`, `Settings(section: String? = null)`,
  `NotificationSettings(accountId)`,
  `Diagnostics`, `Licenses`, `About`, `More`,
  `AccountDetail(accountId)` and `AddAccount`. The optional folder fields are
  used only by notification deep links and favorite navigation;
  `SETTINGS_SECTION_UPDATES` is the settings section value used by update
  deep links. Bottom bar:
  Files · Favorites · Transfers · More. It remains visible on every signed-in
  shell destination, with detail destinations selecting the tab that owns them
  (add/re-authentication flows are unselected). `FilePreview` is a Files-owned
  detail destination even when it was reached from a favorite or transfer row.
  The Files home has two
  account-count shapes. With exactly one account, `Storages(accountId)` is the
  Files root and the server list is not part of normal navigation; that
  account's remembered `Folder(accountId,path)` may be restored above the
  storage list. With two or more accounts, `Servers` is the Files root; server
  rows expose account identity, auth/problem state and the top-bar add-account
  action. Opening a server enters `Storages(accountId)`, then folders form the
  strict `Servers → Storages(accountId) → Folder(accountId,path)` hierarchy.
  Opening a server restores that same account's remembered storage/folder
  location when one exists, never reuses another account's path and does not
  schedule or cancel any background work. Unsafe, malformed or server-missing
  remembered locations fall back to `Storages(accountId)`. When the account
  count crosses between one and several, the visible Files hierarchy is
  rewritten to the equivalent shape and preserves its contiguous folder chain.
  Selecting the Files tab returns to the active shape's root (`Servers` or
  `Storages`), while initially entering or explicitly opening a server may
  restore its remembered folder. There is no UI-level active or current account.
  The signed-in shell Scaffold is the single status-bar inset boundary for
  shell destinations: its content applies and then consumes the Scaffold's
  `innerPadding` before hosting the NavHost. Shell-hosted screens must not add
  their own status-bar padding or otherwise reapply system-bar insets; their
  Material top bars inherit the already-consumed insets, while plain content
  headers start directly in the shell-padded content area. Destinations outside
  the signed-in shell own their inset handling separately.
  `Favorites` and `Transfers` are aggregate screens labelled/grouped by
  account, and row actions/details use the row-owning account. Favorites
  include plain bookmarks and offline-enabled rows; only offline-enabled rows
  expose freshness/sync state. Favorite folders open their browse location,
  while favorite non-media files use the same local-or-download open path as browse rows.
  Audio and video rows from browse and Favorites instead open the per-account
  `MediaViewer` destination; playback uses an existing pinned local copy when
  present, otherwise the authenticated filex download URL through a Media3
  OkHttp data source that supports HTTP range seeks. The player pauses when
  its lifecycle stops, is released with the destination, keeps the external
  open/share actions as fallbacks and selects the owning Files tab in the
  bottom bar.
  Each favorite row has exactly an offline-sync toggle and a filled unfavorite
  star; a plain favorite covered by an offline-enabled parent shows that
  inherited state as a disabled filled offline icon rather than an
  independently syncable root. Cache sizes and cache reset actions live in
  Settings, with only manual sync-all in the Favorites top-bar overflow.
  Browse rows carry a reactive star fast path for the same
  favorite/unfavorite operations.
  `Shares` and `Notifications` are per-server screens reached from
  `AccountDetail(accountId)`; More lists each account once in its Accounts
  section instead of duplicating per-account destination rows. The bell badge
  aggregates unread counts across accounts, while notification rows and deep
  links keep their owning account.
- Deep links (internal, from notifications): intent extras on `MainActivity`
  `nav_account_id`, `nav_target_kind`, `nav_storage`, `nav_path`, `nav_share`,
  `notif_id`, `nav_open_notification_settings` (instant-push re-authentication),
  `nav_open_update_settings` (update availability), `nav_pin_id` (sync
  notifications open pin details). New notifications always
  carry the owning account id; a legacy pre-T-23 link without `nav_account_id`
  resolves only to the preserved legacy account when that row exists. Folder deep
  links are opened through the full hierarchy for the current Files shape
  (`Servers → Storages → Folder` with several accounts, `Storages → Folder`
  with one). Unknown, malformed or unowned account ids do not fall back to
  another account: the user lands on the shape-appropriate Files home with a
  non-destructive shell error state.
- Workers (`.work`): `SyncAccountWorker` (periodic per-account fan-out, unique
  `sync-account-<accountId>`), `SyncPinWorker` (unique
  `sync-<accountId>-<pinId>`, one pin per run, `KEEP` unless replacing an idle
  stale request; retry on I/O/remote failures and failure plus re-auth state on
  auth failures), `TransferWorker` (unique `transfer-<accountId>-<id>`, `KEEP`),
  `NotificationPollWorker` (periodic `notif-poll-<accountId>` and one-time
  `notif-now-<accountId>` for exactly one account; input validation and durable
  account existence checks make missing/mismatched work a successful no-op),
  `CacheSweepWorker` (daily and global over both legacy and account-scoped
  view-cache layouts). Manual "sync all" fans out to offline-enabled favorites
  in every account but has no durable global WorkManager identity.
- Self-update (`.update`, ADR-0010): `GitHubReleasesClient` reads public
  GitHub Releases without credentials; `ReleaseCatalog` accepts only stable,
  non-draft releases whose semantic version and ADR-0007 `versionCode` are not
  downgrades and whose exact APK/SHA-256 asset pair exists. `UpdateCheckWorker`
  repeats that stable-only selection in daily background work and posts at most
  one low-importance availability notification per version; it never downloads
  the APK. That check is enabled by default, follows the unmetered-only update
  network preference, and is cancelled by the background-check opt-out.
  `UpdateDownloadWorker` downloads through the GitHub asset API under
  network constraints, verifies the
  checksum, then `ApkSignatureVerifier` requires the archive package id, expected
  non-downgrading `versionCode` and exact current signer certificate set to match
  the running app before recording a `DownloadedUpdate`. `UpdateInstallActivity`
  re-runs that verification and then starts the system package-installer intent;
  there is no silent install path. Download and install verification outcomes and
  missing-file detection are logged through `AppLog` without artifact paths, and
  install-time verification failures are persisted as reason-specific UI state.
  `UpdateApkStorage` owns `filesDir/updates/` (`cacheDir/updates/` is a legacy
  location only); a verified download deletes superseded `.apk`/`.apk.part`
  artifacts, startup sweeps delete stale partials and artifacts whose stored
  version is no longer an upgrade, and invalid install re-verification deletes
  the managed artifact while preserving the concrete failure reason.
  Debug `.debug` packages are not compatible with release updates.
- Foreground notifications: channel `progress` (low importance),
  `foregroundServiceType="dataSync"` declared on WorkManager's
  `SystemForegroundService` in the manifest with
  `FOREGROUND_SERVICE_DATA_SYNC` permission; `POST_NOTIFICATIONS` requested on
  Android 13+ when the user first starts a transfer (or from later settings/pin
  flows), never at launch.
- Providers: `FileProvider` (`${applicationId}.files`, paths `cache/diag/` for
  exported diagnostics plus `pins/`, `cache/open/` for transfer/viewer files,
  `files/updates/` for verified update APKs and legacy `cache/updates/` for
  pre-fix update artifacts),
  `PinsDocumentsProvider` (`${applicationId}.documents`). The DocumentsProvider
  exposes one root per signed-in account. Both the root id and root document id
  are `account:<accountId>`; the title is `filex – <display name or host>` and
  the summary contains the server URL plus user/email, with an explicit
  sign-in-required marker when that account must re-authenticate. Canonical pin
  documents are `pin:<accountId>:<pinId>:<rel>` (`rel` empty for a folder-pin
  root and the basename for a file pin). It lists only baseline-matching
  working-copy entries plus local-only additions from offline-enabled favorites,
  opens files directly from the owning account's pin mirror, and schedules the
  owning pin's debounced
  account-scoped sync after writable closes and after create/delete/rename of
  entries below a folder pin. Pin roots themselves are structural sync roots
  and are not mutable through SAF. Legacy `pin:<pinId>:<rel>` inputs are a
  compatibility alias only when the preserved pin id resolves unambiguously to
  one existing account; rename returns the canonical id and listings never emit
  legacy ids. The legacy virtual `pins` tree root is accepted only when the
  migrated legacy account is the sole account, so legacy tree access may need
  to be re-granted after upgrading. `SyncPinExecutor` notifies the
  account-aware children URI after every attempted run.
- Notification channels: `progress`, `incoming`, `comments`, `problems`,
  `shares`, `activity`, `server`, `sync`, `transfers` (ADR-0005).
- `Notifier` (`.notify`) is the single Android-notification surface for server
  bell rows and local transfer/sync completion events. Notification state,
  shown-row dedupe and high-water marks are keyed by account;
  `NotificationRepository.poll(accountId)` returns categorized rows carrying
  their owner and `Notifier.notifyBell(rows)` posts them. Android tags and
  pending-intent identity include the account id, so identical server-side row
  ids on different accounts do not collide. Deep links use the extras listed
  above and `NotificationDeepLinkRouter`. `TransferNotifier` only builds the
  specialized foreground progress and open/share-ready notifications needed by
  transfer workers.
- Browse transfer entry points: file rows open directly. Audio/video rows use
  the account-aware `MediaViewer` surface before any open download; once another
  view-purpose local file exists, the signed-in shell routes supported types to
  `FilePreview`. Edit/share requests and types without an in-app surface still
  enter `OpenFileActivity`. `TransferPurpose.OPEN_EXTERNAL` is the durable
  explicit external-view variant used by the details sheet's Open in another
  app action and the media player's external-open fallback; it bypasses preview
  both when the file is already local and after a download finishes. Open-ready
  notifications use the same split: previewable view actions deep-link
  to the shell preview, while other actions open the external trampoline. The
  file details sheet wires Open in another app, Share content (`ACTION_SEND`
  through FileProvider) and Save to device (`ACTION_CREATE_DOCUMENT` + SAVE_AS),
  and the writable-folder FAB wires
  multi-file `ACTION_OPEN_DOCUMENT` uploads with replace/keep-both/cancel
  collision prompts. `ShareTargetActivity` provides the share-sheet folder
  picker and enqueues into the chosen writable folder. With one account it
  keeps the original folder-first flow; with several it first shows an account
  picker whose default is `lastShareAccountId` (falling back to the first
  account). Enqueueing stores the explicit account id and remembers that
  account for the next picker.
- UnifiedPush (`.push`): `FilexPushService` is the non-exported connector
  `PushService`. `push_registrations.up_instance` is the connector default
  instance for the migrated legacy account and `acct-<accountId>` for accounts
  registered later; endpoint, message, failure and unregistered events are
  routed by instance to the owning account, and unknown/malformed instances are
  ignored. Per-account `UnifiedPushController` instances own independent
  registration/re-auth state. Each controller keeps the password-login session
  only in memory, stores only the registration metadata listed above, treats
  every push message as a wake-up for that account's one-time
  `notif-now-<accountId>` worker, and never displays the raw push payload. An
  endpoint rotation without an in-memory session posts that account's re-enable
  notification opening notification settings. Turning the feature off and
  signing out unregister only that account's connector instance; the server-side
  device is not deleted because no session is retained.

## Multi-account contract deltas (ADR-0008)

This section records the implemented ADR-0008 contracts. T-20 implemented
account identity, schema v3, migration, scoped credentials and scoped
disk/cache layout. T-21 implemented the account directory, explicit
account-keyed repository/DAO operations, account-owned `ServerConnection`
cache, and per-account unauthorized attribution. T-22 implemented
account-scoped sync/transfer worker identity, manual fan-out, row validation,
selective account cancellation and legacy sync/transfer work migration. T-23
implemented account-scoped notification state, polling identity, deep links
and UnifiedPush routing. T-24 implemented the account-aware DocumentsProvider
contract. T-25 implemented account management UI, account-aware server
navigation, selective sign-out orchestration and share-target
account selection. T-26 implemented the server-rooted Files hierarchy and
aggregate-screen account ownership; the current one-account collapse is
defined above. T-27 hardened the implementation
against two independent disposable servers and a generated v0.1 upgrade
fixture. ADR-0008 remains the rationale and migration authority.

### Connection ownership

The single-current connection contract is replaced by the implemented
account-explicit provider:

```kotlin
interface ServerConnectionProvider {
    suspend fun connection(accountId: AccountId): ServerConnection?
}
```

`AccountConnectionProvider` implements it and caches by
`(accountId, normalizedServerUrl, diagnosticsLogging)`. A connection captures
the token provider for exactly one account at client construction.
`FilexClient.Config` carries a per-client unauthorized hook so a 401 can
mutate only the owning account's auth state. An explicit `evict(accountId)`
operation remains a later lifecycle addition if account removal requires it.

### SettingsStore and AccountRepository deltas

Account-scoped `TokenStore` is implemented as described above. No unscoped
credential accessor remains; only internal legacy-ciphertext migration helpers
exist until startup migration cleanup completes.

`SettingsStore` remains app-global for sync interval/network/charging,
transfer parallelism, browse sort, cache limit, notification category toggles,
theme, diagnostics logging and onboarding state. It also exposes:

```kotlin
val lastShareAccountId: Flow<AccountId?>
val serverLocations: Flow<Map<AccountId, String?>>  // present null = storage list
suspend fun setLastShareAccount(accountId: AccountId?)
suspend fun setServerLocation(accountId: AccountId, path: String?)
suspend fun clearServerLocation(accountId: AccountId)
```

`PendingAuth.accountId` is null for add-account and non-null when
re-authenticating that account. Server URL, wire profile, capabilities and
push registration are per-account Room state, not settings. Legacy settings
keys exist only as migration inputs until `AccountMigrationManager` completes.

`AccountRepository` is the account directory/auth facade. Its implemented
minimum operations are:

```kotlin
fun observeAccounts(): Flow<List<ServerAccount>>
fun observeAuthState(accountId: AccountId): Flow<AuthState>
val browserAuthResults: SharedFlow<AuthResult>  // lets in-progress browser auth UI observe external callbacks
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
include the account explicitly. The implemented minimum signatures are:

```kotlin
class BrowseRepository {
    fun observeFolder(accountId: AccountId, path: String): Flow<FolderState>
    suspend fun refresh(accountId: AccountId, path: String): RefreshResult
    suspend fun createFolder(accountId: AccountId, parentPath: String, name: String): RefreshResult
    suspend fun delete(accountId: AccountId, path: String): RefreshResult
}

class PinRepository {
    suspend fun favorite(accountId: AccountId, entry: RemoteEntry): FavoriteResult
    suspend fun pin(accountId: AccountId, entry: RemoteEntry): PinResult          // enable/create offline sync
    suspend fun enableOffline(accountId: AccountId, pinId: Long): PinResult
    suspend fun disableOffline(accountId: AccountId, pinId: Long, discardLocalChanges: Boolean): UnpinResult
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
creation/revocation and mark-read. `NotificationRepository` also exposes a
read-only map of per-account unread counts for the shell badge; aggregation
there is presentational only and never chooses an execution owner. The pure
Kotlin `PinSpec` remains engine-local (`id`, `remoteRoot`, `isFile`); it
deliberately has no account field so `:core:sync` stays independent of account persistence. Ownership is
enforced at the boundary that constructs the engine: `SyncRunner` resolves the
pin by `(accountId, pinId)`, `RoomSyncStateStore` is constructed for exactly
one account, and baseline/state/issue rows are keyed by that account plus
`pinId` even though pin row ids are globally unique. This redundancy is a
safety contract, not an efficiency mistake.

### Worker identity deltas

Implemented sync and transfer unique names and tags:

| Work | Unique name | Tags |
| --- | --- | --- |
| periodic account sync fan-out | `sync-account-<accountId>` | `account:<accountId>`, `sync-account` |
| one pin | `sync-<accountId>-<pinId>` | `account:<accountId>`, `sync-pin` |
| one transfer | `transfer-<accountId>-<transferId>` | `account:<accountId>`, `transfers` |
| notification periodic | `notif-poll-<accountId>` | `account:<accountId>`, `notif-poll` |
| notification immediate | `notif-now-<accountId>` | `account:<accountId>`, `notif-poll` |
| cache sweep | unchanged global name | no account |

Sync, transfer and notification workers receive account id in input data and verify it against
the durable row before executing. A missing row or account mismatch is a
successful no-op; workers never fall back to any other account. Legacy v0.1
sync/transfer names (`sync-all`, `sync-<pinId>`, `transfer-<id>`) are migration
inputs only: cancel and requeue unfinished work once, idempotently, without
duplicating already migrated scoped work. Legacy notification names
(`notif-poll`, `notif-now`) are likewise migration inputs only: cancel and
requeue unfinished work once for the preserved legacy account when it is
signed in. Selective sign-out cancels by tag
`account:<accountId>` and never calls `cancelAllWork()`.

### External-surface delta

`ShareTargetActivity` chooses an account before choosing a folder. It uses
`lastShareAccountId` only as a picker default, not as hidden execution state.

### Navigation deltas

T-25 implemented account-aware routes and T-26 completed the hierarchy with
these type-safe routes:

```kotlin
@Serializable data object Servers
@Serializable data class Storages(val accountId: String)
@Serializable data class Folder(
    val accountId: String,
    val path: String,
    val selectedPath: String? = null,
    val trashPath: String? = null,
)
@Serializable data object Favorites
@Serializable data class PinDetail(val accountId: String, val id: Long)
@Serializable data class Shares(val accountId: String)
@Serializable data class Notifications(val accountId: String)
@Serializable data class NotificationSettings(val accountId: String)
@Serializable data class AccountDetail(val accountId: String)
@Serializable data object AddAccount
```

`Favorites` and `Transfers` remain aggregate bottom-level screens, labelled or
grouped by account with row-owned mutations/details. `Servers` is the permanent
home root even with one account. Opening a server enters the remembered
location or storage list for exactly that account. It never reuses a remote
path across accounts and never schedules or cancels background work. The
implemented hierarchy is `Servers → Storages(accountId) →
Folder(accountId,path)`. Shares and notifications use per-server reachability:
More lists each account once, `AccountDetail(accountId)` is the drill-down for
that account's notifications, notification settings, shares, re-authentication
and sign-out, and no destination aggregates or infers an account.

### Selective sign-out contract

`signOut(accountId)` performs only the account-scoped sequence in ADR-0008:
block new enqueueing, cancel `account:<accountId>` work, unregister that UP
instance, clear that token/alias, delete only
`filesDir/pins/<accountId>` and `cacheDir/open/<accountId>`, delete the account
row (cascading owned rows), then clear the share-picker default if needed.
`Wipe.wipeAll` must not be used for ordinary sign-out.
