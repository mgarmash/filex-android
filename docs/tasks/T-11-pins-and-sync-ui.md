# T-11 Offline pins, sync workers and sync UI

Epic: #2, #3. Requirements: FR-4, FR-5 (scheduling, status, visibility),
FR-8 (sync status). Scenarios: A-1..A-5, A-9, A-10 on device.
Depends on: T-08, T-09, T-10.

## Goal

Pin/unpin from the browser, background sync on schedule and on demand,
honest offline state everywhere, and a screen that shows every pin's status,
issues and conflicts.

## Scope

- `PinRepository` (`:core:data`): `pin(entry)` (rules of ADR-0003: covered by
  a parent → no-op with message; absorbs children: re-key baseline with
  `BaselineDao.rekey`, delete child pins, all in one transaction; creates the
  local root dir), `unpin(pinId, discardLocalChanges)` (dry-run check of
  local changes via `Planner` over the local walk + baseline → returns
  `NeedsDecision(uploads, deletes)` when not discarding), `observePins()`,
  `availability(path): Flow<Availability>` (`OFFLINE` / `PARTIAL` (◐) /
  `SYNCING` / `ONLINE` / `ISSUE`) computed from pins + baseline +
  local file existence (ADR-0003 "What is available offline"),
  `localBytes(pinId)` recomputed after each run.
- Workers (`:app/.work`): `SyncAllWorker` (periodic per settings, constraints
  per ADR-0004 "Triggers"; re-scheduled with `UPDATE` policy when settings
  change; `MANUAL` cancels it) enqueues `SyncPinWorker` per pin
  (unique `sync-<pinId>`, `KEEP`). `SyncPinWorker` runs `SyncRunner`, uses
  `setForeground` (dataSync) when the plan has > 20 transfers or > 50 MiB,
  progress notification "Syncing <pin> — 120/11 704, 1.2 GB of 52.6 GB",
  handles `onStopped` (cancellation → checkpoint written by the engine),
  `Result.retry()` on `RemoteUnavailable`/IO, `Result.failure()` on
  `AuthFailure`. "Sync now" enqueues expedited work
  (`setExpedited(RUN_AS_NON_EXPEDITED_WORK_REQUEST)`).
- Pin/unpin UI: details sheet and row long-press menu "Make available
  offline" / "Remove offline copy"; unpin with local changes → dialog
  (Sync now / Discard / Cancel). Badges in the folder list from
  `availability`. Open a file: if `OFFLINE`, open the local copy (no network);
  "Open for editing" (`ACTION_EDIT`, read+write grant) only for offline
  files; on return schedule `sync-<pinId>` with 10 s delay.
- Offline-mode browsing of pinned trees: if the network is down and the
  folder is inside a pin, the folder screen shows the cached listing and
  marks entries available locally as openable; others greyed "Not available
  offline".
- Offline tab: summary card (total local size of pins, view cache size with
  "Clear cache"), list of pins: name, path, status chip (Idle · Queued ·
  Syncing with progress · Error · Missing on server · Local copy missing ·
  Holding N · Sign-in required), last success time, local size; actions:
  Sync now, Open folder, Remove. "Sync all" in the top bar.
- Pin detail screen: last run summary (desktop `pass` fields), issues list
  (conflict copies made — tap opens the folder with the copy selected; mixed
  folder/file; name too long; failed with error text), hold card "N local
  items are waiting: Upload them" (clears hold → next run uploads), missing
  on server card (A-10) with "Remove offline copy" and "Open parent folder".
- Local notifications for sync (channel `sync`): conflicts and errors (one
  per run per pin, deduped), optional "N files updated in <pin>" (off by
  default) — via a `Notifier` interface that T-13 also uses.

## Tests

- `PinRepository` (Robolectric Room): covered pin, absorb re-keys baseline
  and keeps files, unpin with changes returns NeedsDecision, discard deletes
  local tree, availability states.
- `SyncPinWorker` with `work-testing` + `FakeRemoteFs` injected through the
  container: success, retry on IO, failure on auth, cancellation mid-run
  leaves a checkpoint (baseline rows > 0).

## Acceptance (device/emulator against the local test server; record results in the PR)

- A-1: pin a server folder with 2 000 files (script-generated) → first sync
  completes; kill the app mid-sync → resumes without duplicates or conflict copies.
- A-2/A-3/A-4 by editing/deleting on the server with curl and on the phone
  via "Open for editing"/delete.
- Airplane mode: pinned files open; unpinned show "Not available offline".
- A-10: rename the pinned folder on the server → pin shows "Missing on
  server", nothing deleted locally, nothing uploaded.
- CI green.
