# T-16 DocumentsProvider for offline content

Epic: #2. Requirements: FR-4 ("browsable and openable without a network"),
VISION ("integrate with … file providers"). Depends on: T-11.

## Goal

Other apps (system Files app, editors, "Attach file" pickers) can browse,
open, edit and create files inside pinned folders through the Storage Access
Framework. Changes are synced back.

## Scope

- `PinsDocumentsProvider : DocumentsProvider`, authority
  `${applicationId}.documents`, `android:permission="android.permission.MANAGE_DOCUMENTS"`,
  `grantUriPermissions="true"`, exported, intent filter
  `android.content.action.DOCUMENTS_PROVIDER`.
- One root "filex – <server host>" (`FLAG_SUPPORTS_CREATE`,
  `FLAG_SUPPORTS_IS_CHILD`, `FLAG_LOCAL_ONLY` not set) whose children are the
  pins (folder pins as directories, file pins as files). Hidden when signed out.
- Document id = `pin:<pinId>:<rel>`. Never accept ids with `..`.
- `queryChildDocuments` lists the local working copy (only files the
  availability rules call available, plus local-only new files);
  `openDocument` read (`r`) and write (`w`, `wt`, `rw`) via
  `ParcelFileDescriptor.open` with an `OnCloseListener` that schedules
  `sync-<pinId>` with a 10 s delay; `createDocument`, `deleteDocument`,
  `renameDocument` (rename = local rename, synced as delete+add, like the
  desktop) operate on the working copy and schedule sync;
  `notifyChange` on the children URI after each sync run of that pin.
- Not-yet-downloaded files are not listed (no on-demand download through SAF
  in the MVP).

## Tests

- Robolectric: query root/children, open for write then close schedules
  work, create/delete paths, id validation.

## Acceptance

- Manual on device: in the system Files app "filex" appears; open a pinned
  `.txt` in a text editor via SAF, save, the change is on the server after the
  next sync. CI green.
