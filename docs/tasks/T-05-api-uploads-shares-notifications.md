# T-05 API client: uploads (multipart + staged/resumable), shares, notifications

Epic: #1, #4, #5. Requirements: FR-3, FR-6, FR-7, NFR-4, NFR-5.
Scenarios: A-5, A-6 (client half). Depends on: T-02. Parallel with T-06, T-07.

## Goal

Complete `FilexApi` (docs/ARCHITECTURE.md) and add the high-level `Uploader`
with resumable staged uploads, ported from filex v0.62.1
`backend/internal/cliclient/staged.go` and `api.go` (MIT; add the "Ported
from" header). Reference clone: `/tmp/filex-v0.62.1`. Verified wire shapes:
docs/FILEX-API-NOTES.md.

## Scope

- `UploadSource` abstraction: `size`, `openAt(offset): InputStream` (so a
  `File` or an Android `content://` URI can feed uploads without copying;
  for content URIs that cannot seek, the Android side copies to a temp file
  first — not this task).
- Request bodies stream from the source in 64 KiB chunks; never read a whole
  file or chunk into memory. A chunk's `RequestBody` is replayable
  (`isOneShot = false`) and its `contentLength` is exactly the chunk length.
- `uploadMultipart`: `POST /api/files/manager?action=upload`, multipart form
  fields `path` (destination dir), optional `expect`, then `file[]` with the
  name. Answer: listing of the destination dir → return the `RemoteEntry` of
  the uploaded name if present (else null).
- Staged: `stagedBegin` (`{path, name, size, hash:"sha256:<hex>"}` → `id`,
  `chunk_size`, `offset`), `stagedPut` (`PUT /api/files/upload/{id}`,
  `Content-Type: application/octet-stream`,
  `Content-Range: bytes A-B/total`), `stagedStatus` (`GET`), `stagedCommit`
  (`POST …/commit?expect=`; 202 `{op_id, node_id, path, transfer_state}`),
  `stagedAbort` (`DELETE`), `op` (`GET /api/files/ops/{id}` → `status`
  `ok|failed|partial|running|queued…`, `error`).
- `Uploader.upload(...)` (algorithm of `staged.go uploadStaged` /
  `resumeOrBegin` / `putChunkWithRetry` / `waitForTransfer`):
  1. size < 8 MiB → multipart.
  2. else compute sha-256 (streamed), key = sha256(`baseUrl|remote|localId`);
     bookmark exists with same size+mtime → `stagedStatus`; usable if
     `total_size == size` and `state` is `""` or `staging` → continue at the
     server's `offset`; otherwise delete the bookmark and begin anew.
  3. `begin`; `404`/`501` → fall back to multipart (nothing sent yet).
     Save the bookmark **before** the first chunk.
  4. For each chunk on the server's `chunk_size` grid: up to 5 attempts; before
     a retry wait `attempt*300 ms` and re-ask status: if the server offset
     already covers the chunk, continue; if it differs, continue from it.
     4xx other than 400/408/409 is final. Update the bookmark offset after
     each chunk.
  5. Commit with `expect`; `412` → `PreconditionFailedException` (bookmark
     kept). Poll `op` with 100 ms doubling to 2 s until `ok` (→ delete
     bookmark, return) or `failed`/`partial` (error, bookmark kept).
  6. Cancellation (coroutine cancel) leaves the bookmark; the next call resumes.
- Shares: `createShare` (`POST /api/files/share` `{path, password?: true,
  expires_at?: RFC3339, max_downloads?}` → `share.{id, token, url, has_pin,
  password_pin?, expires_at, max_downloads}` plus top-level `expiry_clamped`),
  `myShares` (`GET /api/shares?limit&offset&active=true` →
  `items[].{share:{id, token, has_pin, expires_at, max_downloads,
  download_count, state, created_at, kind}, node_path, storage_name, url}`,
  `total`), `revokeShare` (`DELETE /api/files/share/{id}` → `{ok:true}`).
- Notifications: `notifications`, `unreadCount`, `markRead`, `markAllRead`
  (shapes in ADR-0005), `pushStatus(session)` and `pushSubscribe(session, …)`
  (send `Authorization: Bearer <session>` instead of the token; answer 201
  device `{id,…}`; `400 push_endpoint_refused|push_keys_invalid`,
  `409 push_unavailable {reason}` mapped to typed exceptions).

## Tests (MockWebServer + `InMemoryUploadBookmarkStore`)

- Multipart: fields order/names, `expect`, 412 mapping, streaming (a 50 MiB
  generated source uploads with heap use bounded — assert the source was read
  incrementally, not that memory stayed low).
- Staged happy path 3 chunks; resume after cancellation between chunk 1 and 2
  (new `Uploader`, same store) continues at the server's offset and sends
  only the missing bytes; lost response (server stores chunk, connection
  dropped → status says offset advanced → no resend); 400 SHORT_CHUNK retry;
  403 final; begin 501 → multipart; commit 412; op `failed` keeps bookmark;
  bookmark size mismatch → begin anew; expired session (status 404) → begin anew.
- Shares and notifications request/response mapping, push session header,
  push error mapping.

## Acceptance

- `scripts/gradlew-locked :core:api:test` green; CI green.
- No `readBytes()`/`readAllBytes()` on file or response bodies in `:core:api`
  main sources (except bounded error bodies ≤ 4 KiB).

## Out of scope

WorkManager, Room bookmark store (T-09/T-10), UI.
