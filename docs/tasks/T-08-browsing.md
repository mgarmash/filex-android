# T-08 Browsing: storages, folders, details, thumbnails

Epic: #1. Requirements: FR-2, NFR-2, NFR-5, NFR-8. Scenario: A-9 (UI half).
Depends on: T-07.

## Goal

Browse every storage and folder the token can open, offline-first from Room,
with thumbnails, details and fast large folders.

## Scope

- `BrowseRepository` (`:core:data`): `observeFolder(path): Flow<FolderState>`
  (rows from `RemoteEntryDao.observeChildren` + `folder_fetches.fetchedAt`),
  `refresh(path)` (calls `list`, maps to rows, `replaceChildren`), errors
  surfaced as a `RefreshError` (offline / not found / forbidden / server) without
  clearing cached rows. `storages()` cached in a pseudo-parent `""`.
- Files tab: storages list (icon, name) → `Folder(path)` screen.
- Folder screen: top app bar with breadcrumb (horizontally scrollable chips;
  tap to jump), `LazyColumn` with stable keys = path, row = icon/thumbnail,
  name (middle ellipsis), size (`Formatter.formatShortFileSize`), modified
  (relative within 7 days, else date), and a status badge slot (filled by
  T-11; default `☁` icon hidden until pins exist). Sort menu: name / modified
  / size, ascending/descending, folders first always; persisted per app.
  Pull to refresh (`PullToRefreshBox`); automatic refresh on open if the cache
  is older than 30 s. Offline banner with "Last updated <time>". Empty and
  error states. A folder of 5 000 entries scrolls without jank: map rows off
  the main thread, no per-row I/O, thumbnails only for visible rows.
- Thumbnails: Coil 3 `ImageLoader` in AppContainer with an OkHttp
  network fetcher using the authenticated client, memory cache default, disk
  cache `cacheDir/thumbs` 200 MiB. URL = server base + `thumb_url` (already
  signed) when present; otherwise no thumbnail (type icon). Placeholder =
  type icon by extension/mime.
- File details bottom sheet: name, full path (copyable), size (exact bytes
  too), modified, type, server node id; action slots (Open, Save to device,
  Pin, Share link, Delete) — wired by T-09/T-11/T-12; this task wires
  **Delete** (confirm dialog → `delete` → refresh; "moved to the server
  trash") and **New folder** (FAB menu in a writable folder; name validation:
  non-empty, no `/`, not `.`/`..`).
- Read-only folders (`read_only: true`) hide write actions.

## Tests

- `BrowseRepository` with MockWebServer + in-memory Room (Robolectric):
  refresh replaces rows, error keeps rows, 404 → NotFound state.
- Compose test: list renders rows, sort change reorders.
- Macro sanity (JVM): mapping 5 000 DTOs to rows < 200 ms.

## Acceptance

- Manual: browse the local test server (and read-only browse f.mgr.sh is
  allowed — no writes there), airplane mode shows cached folder with banner,
  5 000-file folder (create it on the test server with a loop) scrolls smoothly.
- CI green.

## Out of scope

Open/download/upload (T-09), pins (T-11), shares (T-12), search (Later).
