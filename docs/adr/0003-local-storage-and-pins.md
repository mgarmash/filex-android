# ADR-0003: Local storage layout, pins, caches and file access

Status: accepted (2026-12-07). Covers FR-2, FR-3, FR-4, NFR-4, NFR-5.
Resolves REQUIREMENTS open question 6. Amended by ADR-0009: in product language
a "pin" here is now an offline-enabled favorite; lightweight favorites without
offline sync do not create mirrors or sync roots, and absorbed child rows are
demoted to plain favorites rather than deleted as bookmarks.

## Decision

### Where bytes live

| Kind | Location | Evicted by |
| --- | --- | --- |
| Pinned content (the sync working copy) | `filesDir/pins/<storage>/<path…>` — a mirror of the server path, like the desktop's `<root>/<storage>/<path…>` | never automatically; only unpin or sign-out |
| Opened, not pinned (view cache) | `cacheDir/open/<sha1(remotePath)>/<name>` | LRU over a size limit (setting, default 1 GiB), and Android cache pressure |
| Thumbnails | Coil disk cache `cacheDir/thumbs` (default 200 MiB) | Coil LRU |
| Transfer temp files | beside their destination: `.filex-part-<random>` | deleted on failure; swept at app start if older than 24 h and not referenced by a transfer row |

App-private storage only: no storage permissions, no `MANAGE_EXTERNAL_STORAGE`.
Other apps reach pinned files through the FileProvider (open/share) and the
DocumentsProvider (T-16).

### Pins

- A pin is a folder **or** a single file, in any storage the token can list,
  including a storage root (`storage://`). Open question 6 is resolved as "any
  path", matching the desktop's *Keep on this computer*.
- A pin of a folder that is inside an existing folder pin is not created; the
  item shows "Available offline (via <parent>)".
- Pinning a folder that contains existing pins **absorbs** them: the child pins
  are removed, their baseline rows are re-keyed under the new pin
  (`rel = <child prefix>/<child rel>`), their files stay where they are
  (the layout above makes the paths identical), and the next run is incremental
  for those files instead of a first-run merge.
- Unpin: if the pin has local changes not yet uploaded (a planner dry run
  over local snapshot + baseline shows uploads/deletes-remote), ask:
  *Sync now* / *Discard local changes* / *Cancel*. Then delete the pin, its
  baseline, its sync issues and its local subtree. Nothing on the server is
  touched (unpinning is not deleting, as in `filex sync remove`).
- Pins and the baseline are in Room; the local tree is the working copy. After
  reinstall or "Clear data" there is no database, no files and no backup
  (ADR-0002), so pins come back only when the person pins again and a new
  first-run sync completes (FR-4: never from stale state).

### What is "available offline"

An item is reported as available offline only if it is inside a pin **and**
its baseline row exists **and** the local file exists with the baseline's
local signature. A cached thumbnail or a view-cache copy never counts (epic #2
acceptance).

Badges (same meaning as the desktop app): `✓` available offline, `◐` folder
holding pinned items below, `⟳` syncing now, `☁` online only, `!` sync issue.
Implemented as Material icons with TalkBack labels, not emoji.

### Opening files

- Pinned & available: open the local file through `FileProvider`
  (`ACTION_VIEW`, with `FLAG_GRANT_READ_URI_PERMISSION`; an "Open for editing"
  action uses `ACTION_EDIT` with read+write grant). Edits by the other app land
  in the working copy; the next sync uploads them. After returning from
  `ACTION_EDIT` the app schedules a sync of that pin.
- Not pinned: download to the view cache (a normal download transfer with
  progress), then open read-only. Editing unpinned files is Later.
- "Save to device": `ACTION_CREATE_DOCUMENT` (SAF) and stream the file there.

### Room is the UI's source (NFR-2)

Folder listings are written to Room (`remote_entries`) and the UI observes
Room. A refresh replaces the folder's rows in one transaction. Without a
network the last listing is shown with an offline banner and its fetch time.

### Atomic writes (NFR-4)

Every file the app writes into `pins/` or `open/` is written to a
`.filex-part-*` sibling, `fsync`ed (`FileChannel.force(true)`), then moved into
place with `Files.move(tmp, dest, ATOMIC_MOVE, REPLACE_EXISTING)`, then its
mtime is set to the server's `last_modified`. A crash mid-write leaves the
previous version intact.
