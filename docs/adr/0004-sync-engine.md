# ADR-0004: Two-way sync engine (design note)

Status: accepted (2026-12-07). Covers FR-5, NFR-4, scenarios A-1..A-5, A-9,
A-10. Required by epic #3 before coding.

## Decision: port the filex desktop engine, rule for rule

The reference is `BRF-Tech/filex` at tag **v0.62.1**,
`backend/internal/filesync/` (MIT, so porting is allowed; every ported file
carries a header comment `Ported from BRF-Tech/filex backend/internal/filesync/<file>.go (MIT)`).
The user-facing rules are in filex `docs/SYNC.md`. We port the *logic*; we do
not port the desktop-only parts (OS file locks, inotify watching, safe-name
mapping for Windows/macOS, local trash sweep, live WebSocket, rate limits,
sync windows).

The engine lives in `:core:sync` (pure Kotlin/JVM) and has two halves, exactly
like the original:

1. `Planner.plan(local, remote, base, options): List<Action>` — a **pure
   function**: no I/O, no clock (time is passed in `PlanOptions.now`).
2. `SyncEngine.run(pin)` — performs the actions through interfaces and writes
   the baseline through the ledger.

## Data model (`:core:sync`)

```kotlin
data class Node(val rel: String, val isDir: Boolean, val size: Long, val modMillis: Long) {
    val signature: String get() = if (isDir) "dir" else "$size:$modMillis"
}
typealias Snapshot = Map<String, Node>                // key = rel path, "" never present
data class BaselineEntry(val local: String, val remote: String, val isDir: Boolean)
typealias Baseline = Map<String, BaselineEntry>
enum class ActionKind { UPLOAD, DOWNLOAD, MKDIR_REMOTE, MKDIR_LOCAL, DELETE_LOCAL, DELETE_REMOTE, CONFLICT }
data class Action(
    val kind: ActionKind, val rel: String, val reason: String,
    val conflictName: String? = null, val remoteMod: Long = 0, val remoteSize: Long = 0,
    val mixed: Boolean = false, val hold: Boolean = false,
    val localSig: String = "", val remoteSig: String = "",   // plan-time signatures, "" = absent
)
data class PlanOptions(val firstRun: Boolean, val now: ZonedDateTime?)
```

Rel paths are `/`-separated, relative to the pin root, NFC as received from
the server; the local walk produces the same form.

## Planner rules (verbatim port of `plan.go`)

Per path, over the union of local, remote and baseline keys, sorted shallow
first (depth, then lexicographic):

| Local | Remote | Baseline | Result |
| --- | --- | --- | --- |
| dir | absent | present, not first run | `DELETE_LOCAL` "folder removed on the server" |
| dir | absent | otherwise | `MKDIR_REMOTE` |
| absent | dir | present, not first run | `DELETE_REMOTE` "folder removed locally" |
| absent | dir | otherwise | `MKDIR_LOCAL` |
| dir | dir | any | nothing |
| dir/file | file/dir | any | `CONFLICT(mixed=true)`: nothing is touched, reported |
| file | file | absent and same size and \|Δmtime\| ≤ 2000 ms | nothing (adopt twins) |
| file | file | — | lChanged = no row or row.local ≠ sig; rChanged likewise; neither → nothing; local only → `UPLOAD`; remote only → `DOWNLOAD`; both → `CONFLICT` |
| file | absent | absent | `UPLOAD` "new file" |
| file | absent | present, first run | `UPLOAD` |
| file | absent | present, row.local ≠ sig | `UPLOAD` "deleted on the server but edited here - kept" (edit beats delete) |
| file | absent | present, unchanged | `DELETE_LOCAL` |
| absent | file | absent | `DOWNLOAD` |
| absent | file | present, first run | `DOWNLOAD` |
| absent | file | present, row.remote ≠ sig | `DOWNLOAD` "…edited on the server - kept" |
| absent | file | present, unchanged | `DELETE_REMOTE` |
| absent | absent | present | nothing (row dropped) |

Then every action gets `localSig`/`remoteSig` from the plan-time snapshots,
and the list is stable-sorted: non-deletes first (shallow-first kept), deletes
deepest-first.

`conflictName(rel, now)`: `"<stem> (server copy yyyy-MM-dd HH-mm)<ext>"` in
the device's local time zone; existing markers are stripped first with the
regex `(?:\s*\((?:server|local) copy(?: \d{4}-\d{2}-\d{2} \d{2}-\d{2})?\)(?: \(\d+\))?)+$`
(never nest markers; if stripping leaves an empty stem keep the original).
`ext` is the substring from the last `.` of the base name (Go `path.Ext`
semantics: `".bashrc"` → stem `""`, ext `".bashrc"`). Names must be
byte-identical to the desktop's so two clients produce the same copies.

**Hold** (`hold.go`): on a first run, if the plan has more than 100 `UPLOAD`
actions and the remote snapshot contains at least one file, hold: remove every
`UPLOAD` and `MKDIR_REMOTE` whose path has no baseline row, mark `CONFLICT`s
on such paths `hold=true`. The pin records `holding=true, heldCount=N` before
any action runs. The UI offers *Upload them* (clears the hold; the next run
uploads). *Discard* is Later. On a phone this mostly matters after an absorb
or a re-pin over leftovers, but the rule is ported because it is cheap and it
is the safety net.

## Engine run (one pin)

```
run(pin):
  acquire per-pin mutex (in-process) — WorkManager unique work keeps one run per pin
  base, hadBaseline = store.loadBaseline(pin)         firstRun = !hadBaseline
  guard missing mirror: local root missing AND base not empty → fail
        "local copy missing" (never treat as mass delete)
  local  = localFs.walk(root)                          ignores .filex-part-* and non-regular files
  remote = remoteFs.walk(pin.remotePath, concurrency = 4)
        root 404 → PinStatus.REMOTE_MISSING, stop, touch nothing (A-10)
        any other listing error (timeout, 5xx, proxy page) → fail the run (never "deleted")
        401 → AuthFailure (stops all work, ADR-0002)
  actions = plan(...); apply hold
  ledger = Ledger(base)
  phase 1: mkdirs (serial, shallow first)
  phase 2: uploads + downloads, concurrency = settings.transfers (default 3)
  phase 3: deletes and conflicts, serial, planner order
  ledger.checkpoint() every 50 settled actions or 15 s (whichever first)
  finally (NonCancellable): ledger.resolvePending(); ledger.save(); store.saveCursor()
```

Action execution, each with its at-the-moment precondition:

- `DOWNLOAD`: fetch to `.filex-part-*` in the destination dir with
  `Range: bytes=0-` (or `bytes=<partial>-` when resuming a partial whose
  recorded `remoteSig` still matches); refuse any body whose length is not the
  listed size (a `202 {"state":"preparing"}` or a proxy page must never be
  installed); then `stillAsPlanned(dest, localSig)` — if the local file changed
  meanwhile, delete the temp file and skip (next pass conflicts); else atomic
  install + set mtime to `remoteMod`. Ledger row: `(localSigAfterInstall, remoteSig)`.
- `UPLOAD`: ensure the remote parent exists only if the snapshot does not show
  it; upload with `expect = remoteSig.ifEmpty { "none" }`; `< 8 MiB` multipart,
  otherwise staged (ADR-0003 / T-05). `412` → skip, not an error (next pass
  conflicts). Ledger row from the server's answer if it names the file,
  otherwise `pending` (resolved by listing that folder at the end).
- `DELETE_LOCAL`: `stillAsPlanned(path, localSig)` (a folder must also contain
  no tracked entries) then delete (no local trash; the server's trash holds
  it). Row dropped.
- `DELETE_REMOTE`: `POST ?action=delete` (goes to the server trash). Row
  dropped. Not conditional on the server; the window is one request (same as
  desktop).
- `CONFLICT` (not mixed): fetch the server copy to a temp file;
  `stillAsPlanned(local, localSig)`; compare bytes (64 KiB buffers): same →
  settle with `(localSig, remoteSig)`; held → skip; different → pick a free
  side name (`freeSideName`: append ` (2)`, ` (3)`… before the extension,
  checking both the local dir and the remote snapshot, fit to 255 UTF-8 bytes
  keeping marker+extension, at most 10 000 tries), install the temp file there
  with `remoteMod`, upload it with `expect=none`, then upload the local file
  over the original with `expect=remoteSig`. If the original's upload fails
  after the side copy exists, the path's row becomes `("", remoteSig)` so the
  next pass plans a plain upload and never makes a second copy.

The ledger follows `ledger.go`: only what the pass *did* is recorded; a failed
or skipped action keeps its old row; untouched in-step paths keep their row;
no-history twins and folders present on both sides get rows. Nothing that
changed after the snapshots is ever folded in.

### Change detection cost (`action=changes`)

Per pin the store keeps `cursor` and `lastFullWalkAt`. A scheduled run first
calls `GET ?action=changes&path=<pin root>&since=<cursor>`:

- `changed == false` and the local walk shows no difference from the baseline
  and `lastFullWalkAt` is younger than 24 h → the pass is "in step", no remote
  walk. Store the new cursor.
- otherwise, or on `501` / missing cursor (old server) → full remote walk.
- The cursor is saved only after a successful pass (a failed pass keeps the
  old cursor so the next run asks again).
- A manual "Sync now" always walks.

### Android specifics

- Local root: `filesDir/pins/<storage>/<rel of pin root>` (ADR-0003). A file pin
  is a one-entry snapshot (port `runFile`).
- No symlinks or special files can appear in app-private storage; the walker
  still skips anything that is not a regular file or directory.
- Name limits: ext4/f2fs accept any name except `/` and NUL up to 255 bytes,
  and are case-sensitive, so the desktop's safe-name mapping is not needed. A
  server name longer than 255 UTF-8 bytes is reported as a sync issue
  ("name too long for this device") and skipped every pass, never renamed.
- Concurrency: transfers 3 (setting 1-4), remote listing 4 folders at a time.
- Cancellation: `SyncWorker.onStopped` / coroutine cancellation stops new
  actions; the `finally` block writes the ledger on `NonCancellable` with a 5 s
  limit, exactly like the desktop's detached finish.
- Android 15+ limits `dataSync` foreground services to 6 h per 24 h. A first
  sync that hits `onTimeout` checkpoints and is rescheduled; progress is never
  lost because of the checkpoint.

### Triggers

- Periodic: `PeriodicWorkRequest` "sync-all" with the user's interval
  (15 min / 30 min / 1 h / 6 h / manual only; default 1 h) and constraints
  (network CONNECTED, or UNMETERED when "Wi-Fi only"; `requiresCharging` when
  "Only while charging"; `requiresBatteryNotLow` always). It enqueues one
  unique `OneTimeWorkRequest` per pin, name `sync-<pinId>`, policy `KEEP`.
- On demand: "Sync now" on a pin or "Sync all" → same unique work, policy
  `REPLACE` only if no run is active (else `KEEP`), marked expedited.
- After a local edit through `ACTION_EDIT` return or the DocumentsProvider:
  enqueue `sync-<pinId>` with a 10 s initial delay (debounce).
- Retries: a failed pass returns `Result.retry()` with exponential backoff
  starting at 1 min; `401` returns `Result.failure()` and flips AuthState.

### Status and issues (FR-5, FR-8)

Per pin: `IDLE | QUEUED | SYNCING(phase, done, total, bytesDone, bytesTotal) |
ERROR(message) | REMOTE_MISSING | LOCAL_MISSING | HOLDING(n) | AUTH_REQUIRED`,
plus `lastSuccessAt`, `lastRunSummary` (planned/applied/uploaded/downloaded/
removedHere/removedServer/conflicts/identical/failed/durationMs — the desktop
`pass` event fields). Per-file issues (`sync_issues` table): conflict copies
made, mixed folder/file, name too long, failed action with error text; cleared
when the path settles.

## Test matrix (JVM, `:core:sync`)

In-memory `FakeRemoteFs` (map of rel → bytes + mtime, injectable failures:
fail on Nth call of a kind, fail mid-body after K bytes, 404 root, 5xx
listing, 412 on upload, 202 preparing body, short body), real `JvmLocalFs`
on a JUnit `TemporaryFolder`, `InMemoryStateStore`, fixed `Clock`. "Killing
the process" = cancel the engine coroutine at an injected point, drop the
engine object, build a new engine over the same store + temp dir.

| ID | Case | Expectation |
| --- | --- | --- |
| P-1..P-n | every row of the rules table above, one test each (port `plan_test.go` cases) | exact action list |
| P-name | conflictName: plain, no ext, dotfile, existing marker, nested markers, ` (2)` suffix | byte-identical to Go output (fixtures listed in T-03) |
| E-1 (A-1) | empty local, populated remote, first run | union merge, zero deletes, mtimes stamped |
| E-1k | same, cancelled after 37 downloads, rerun | no re-download of settled files, no conflict copies, final tree equal |
| E-2 (A-2) | both edited differently | side copy `(server copy …)` both sides, local keeps name, no overwrite |
| E-2s | both edited to same bytes | settled, no copy |
| E-3 (A-3) | delete one side after baseline | delete propagates |
| E-3f | delete one side on first run | no delete; file restored |
| E-4 (A-4) | delete one side, edit the other | edit wins both directions |
| E-5 (A-5) | cancel mid staged upload (after chunk 1 of 3), rerun | resumes from server offset, one final file, no duplicate |
| E-6 | cancel mid download, rerun | partial resumed or redone, never installed short |
| E-7 (A-9) | listing throws IOException / 503 | run fails, nothing deleted, baseline unchanged |
| E-8 (A-10) | pin root 404 | REMOTE_MISSING, no local deletion, no upload |
| E-9 | local root missing with baseline | LOCAL_MISSING, nothing touched |
| E-10 | 202 "preparing" / short body on download | not installed, action failed, retried next pass |
| E-11 | upload 412 (server changed after listing) | skipped; next pass conflicts and keeps both |
| E-12 | local edit between plan and download install | download stands down; next pass conflicts |
| E-13 | conflict side copy uploaded, original upload fails | next pass: plain upload, no second side copy |
| E-14 | hold: first run, 101 local-only files, non-empty remote | uploads held, HOLDING(101), downloads still done |
| E-15 | determinism | same inputs → same action list and same final trees across 20 runs with shuffled fake latencies |
| E-16 | checkpoint | baseline persisted after 50 transfers before the run ends |

The same scenarios run end to end against a disposable filex v0.62.1 in
`:core:sync:integrationTest` (T-19).
