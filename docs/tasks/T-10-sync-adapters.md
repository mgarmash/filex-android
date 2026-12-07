# T-10 Sync adapters: ApiRemoteFs and RoomSyncStateStore

Epic: #3. Requirements: FR-5, NFR-4, NFR-5. Depends on: T-05, T-06, T-04.
Parallel with T-08/T-09.

## Goal

Connect the pure engine to the real server and the real database.

## Scope (`:core:data`, package `.syncstore`)

- `ApiRemoteFs(api: FilexApi, uploader: Uploader, bookmarks)` implements
  `RemoteFs`:
  - `walk(root, concurrency=4)`: BFS over folders, at most `concurrency`
    `list` calls in flight (`Semaphore`), building rel paths relative to root;
    root `NotFoundException` → `RemoteRootMissing`; any other error on any
    folder → `RemoteUnavailable` (the whole walk fails; never partial);
    a file pin root is listed via its parent and filtered to the one name.
    Node = (rel, isDir, size, lastModified). Progress callback every folder.
  - `changes` → `ChangesAnswer`.
  - `download(path, size, dest, resumeFrom)` streams into `dest` (appending
    when resuming) via `FilexApi.download`.
  - `upload(local, path, expect)` via `Uploader` (multipart < 8 MiB, staged
    otherwise); returns the server node when the answer names it.
  - `mkdir`, `delete`, `list`.
  - 401 anywhere → `AuthFailure`.
- `RoomSyncStateStore` implements `SyncStateStore` over `PinDao`,
  `BaselineDao`, `SyncIssueDao` (`loadBaseline` returns null when the pin has
  never completed a save — the `pins.has_baseline` flag from schema v1;
  `saveBaseline` sets it in the same transaction).
- `SyncRunner` (`:core:data`): builds `SyncEngine` for a pin with
  `JvmLocalFs(filesDir/pins/<storage>/<rel>)`, the adapters, the system
  clock and zone, and `transfers` from settings; maps `RunResult`/exceptions
  to pin status fields (ADR-0004 "Status and issues").

## Tests

- `ApiRemoteFs` against MockWebServer: nested walk with concurrency (assert
  ≤ 4 concurrent requests), 404 root, 500 in a subfolder fails the walk,
  file pin, upload small/large path selection.
- `RoomSyncStateStore` with Robolectric Room: baseline round trip 20 000 rows,
  first-run detection, issues replace.
- One end-to-end JVM test: `SyncEngine` + `ApiRemoteFs` + MockWebServer
  dispatcher emulating a tiny filex (index/download/upload/newfolder/delete)
  + temp dir: first run then incremental.

## Acceptance

- `scripts/gradlew-locked :core:data:testDebugUnitTest` green; CI green.
