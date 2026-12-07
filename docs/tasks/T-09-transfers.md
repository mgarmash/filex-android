# T-09 Transfers: queue, background worker, open, save, upload, share-in

Epic: #1. Requirements: FR-3, FR-4 (view cache), NFR-4, NFR-5. Scenarios: A-5
(user uploads), A-9. Depends on: T-05, T-08.

## Goal

User-initiated downloads and uploads run in the background with progress,
cancel and retry, survive process death, and are visible in the Transfers tab.
Files can be opened, saved to the device, and uploaded from the system picker
or the share sheet.

## Scope

- `RoomUploadBookmarkStore` (`:core:data`) implementing `UploadBookmarkStore`.
- `TransferRepository`: `enqueueDownload(entry, purpose)`,
  `enqueueUpload(dir, uri, displayName)`, `cancel(id)`, `retry(id)`,
  `observeQueue()`, `clearFinished()`.
- `TransferWorker` (unique work `transfer-<id>`, `CoroutineWorker`):
  - constraints: network CONNECTED (or UNMETERED if the Wi-Fi-only setting
    is on); backoff exponential 30 s.
  - `setForeground(ForegroundInfo(id, notification, FOREGROUND_SERVICE_TYPE_DATA_SYNC))`
    for transfers > 5 MiB; one progress notification per transfer
    (channel `progress`), updated at most every 500 ms; a Cancel action.
  - Android 15 `onStopped`/`getStopReason`: on stop keep the row `QUEUED`
    (it is retried), never `FAILED`.
  - Download: `download(path, size, offset = partial length if a
    `.filex-part-*` for this transfer exists and the remote signature is
    unchanged)` into the destination dir, atomic install (ADR-0003). Purpose
    `OPEN` → view cache then fire an `ACTION_VIEW` intent via a notification
    tap or directly if the app is in foreground; `SAVE_AS` → stream into the
    SAF `content://` URI chosen with `ACTION_CREATE_DOCUMENT`; `USER` (plain
    download) → view cache.
  - Upload: source = `content://` URI. If `ContentResolver` gives a seekable
    `ParcelFileDescriptor` with a known size, read it directly via
    `UploadSource`; otherwise copy to `cacheDir/upload/<id>` first. Calls
    `Uploader.upload` (resumes after process death through the bookmark).
    Name collision: before upload, if the listing has the name, ask in the UI
    at enqueue time: Replace (expect = current signature) / Keep both
    (append ` (2)`… like freeSideName) / Cancel.
  - 401 → `Result.failure()` and AuthState flip; 412 → failed with "The file
    changed on the server".
- Open: tap a file → if pinned & available, open locally (T-11 hook; until
  then always download) → `FileProvider` URI (`${applicationId}.files`) with
  `FLAG_GRANT_READ_URI_PERMISSION`, chooser; "No app can open this file"
  handled.
- Save to device: details sheet action → `ACTION_CREATE_DOCUMENT` with the
  name and mime → enqueue SAVE_AS.
- Upload: FAB in a writable folder → `ACTION_OPEN_DOCUMENT` (multiple) →
  enqueue uploads into that folder.
- Share-in: `ShareTargetActivity` for `ACTION_SEND` / `ACTION_SEND_MULTIPLE`
  (`*/*`) → folder picker (reuses the browser screen in picker mode with a
  "Upload here" button; only writable folders) → enqueue → finish. Requires
  signed-in state; otherwise "Sign in to filex first".
- Transfers tab: list (active first, then recent 50 finished), each row: name,
  direction icon, progress bar + bytes/total + speed, state, Cancel/Retry;
  "Clear finished".
- View cache eviction: `CacheSweepWorker` daily + after each download: LRU by
  last access over `viewCacheLimitBytes`; never touches `pins/`.
- Stale temp sweep at app start (ADR-0003).
- Permissions: `POST_NOTIFICATIONS` asked when the first transfer is
  enqueued on API 33+ (progress still works without it).

## Tests

- Robolectric + `work-testing` `TestListenableWorkerBuilder`: download to view
  cache with MockWebServer, resume partial, cancel keeps bookmark, upload
  multipart and staged (fake server via MockWebServer dispatcher), process
  death simulated by recreating the worker with the same DB → resumes,
  401 → failure + AuthState.
- `RoomUploadBookmarkStore` round trip.

## Acceptance

- Manual on device/emulator against the local test server: upload a 200 MB
  file, kill the app (`adb shell am kill` and swipe-away) mid-upload, reopen →
  it resumes from the server offset and the server has exactly one file
  (A-5 for user uploads); share a photo from Gallery into a folder; open a PDF;
  save a file to Downloads.
- CI green.

## Out of scope

Sync transfers (T-10/T-11 use the engine, not this queue).
