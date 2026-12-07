# filex API notes

Verified against the `BRF-Tech/filex` source (`main`, cloned 2026-12-08), its
vendored OpenAPI document and the live `f.mgr.sh` instance. This is planning
input, not a stable contract; re-verify before implementation and pin the
server release.

## Server facts

- The deployment used for development: `https://f.mgr.sh` (filex behind nginx).
- Web app: `https://f.mgr.sh/drive/`; admin: `/admin/`.
- WebDAV: `https://f.mgr.sh/dav/`, HTTP Basic, `401` with
  `WWW-Authenticate: Basic realm="filex"` when unauthenticated.
- Desktop package observed on the developer machine: `0.65.1`. The server
  release must be read from the API and pinned in the client.
- OpenAPI 3.1 document: `backend/internal/api/openapi.json` in the filex
  repository. It covers the files API, **not** authentication. It is not served
  at `/openapi.json` on `f.mgr.sh` (404), so vendor it from the pinned source.
- Current spec size: 143 paths, including plugin, assistant and E2E routes that
  the mobile MVP does not need.

## Authentication

- `POST /api/auth/login` establishes a session cookie; `GET /api/auth/me`
  returns the account, permissions and locale.
- `POST /api/tokens` mints a self-service API token for the signed-in person;
  `/api/admin/ai-tokens` is the administrator variant.
- The desktop app uses `/api/auth/desktop/complete`; a mobile client can reuse
  the same idea for a browser hand-off.
- For the MVP, "paste an API token" is the simplest onboarding. A session login
  is a later usability improvement.
- Token scopes: `read`, `write`, `delete`; a token can be limited to one folder
  (`root:` scope). Use the narrowest token that covers the pinned folders.

## Files API, the parts the client needs

All paths are under `/api`.

| Need | Route |
| --- | --- |
| List a folder | `GET /api/files/manager?action=index&path=<storage>://<folder>` |
| Ask whether a folder changed | `GET /api/files/manager?action=changes&path=...&since=<cursor>` |
| Read a file | `GET /api/files/manager?action=download&path=...`, or `GET /api/files/read` |
| File row by id | `GET /api/files/stat` |
| Thumbnail | `GET /api/files/thumb/{id}` |
| Search | `GET /api/files/search`, `POST /api/files/search` |
| Begin staged upload | `POST /api/files/upload/begin` |
| Send a chunk | `PUT /api/files/upload/{id}` |
| Commit staged upload | `POST /api/files/upload/{id}/commit` |
| Upload status / abandon | `GET` / `DELETE /api/files/upload/{id}` |
| Create share link | `POST /api/files/share` |
| List / revoke links | `GET /api/files/share`, `DELETE /api/files/share/{id}` |
| Trash | `GET /api/files/manager/trash`, restore and purge routes |
| Versions | `GET /api/files/versions`, restore and snapshot routes |
| Quota | `GET /api/files/quota/me`, `GET /api/files/quota/storages` |
| Live updates ticket | `POST /api/files/ws-ticket` |

`manager` actions: `index` (default), `subfolders`, `changes`, `search`,
`preview`, `download`, `space`.

## Sync-relevant behaviour

- `action=changes` answers `{cursor, changed}`. It says whether anything under
  the folder changed since the cursor; it does **not** return a list of changed
  paths. A sync run must walk changed folders.
- A cursor from before a server restart is treated as "changed"; a server
  without the endpoint answers `501`, in which case the client must walk.
- Listings carry size and `last_modified`, not a content hash. Change detection
  uses size and modification time, and a suspected conflict is settled by
  downloading the server copy and comparing bytes. This is exactly the desktop
  engine's rule in `docs/SYNC.md`.
- Uploads are staged and resumable: `begin`, chunks, `commit`. Spool space is
  required server-side, so the client must not assume an instant write.
- Deletes over WebDAV go to the filex trash; over REST the normal delete route
  is used. A sync delete is recoverable only while the trash retention holds.
- The desktop engine's safety rules are the reference: first run never deletes;
  both differing copies are kept; an edit beats a delete; settled transfers are
  checkpointed.

## Push notifications

- filex has Web Push for browsers (VAPID) and a notification bell; it has no
  FCM integration and no mobile push API.
- filex webhooks can notify an external service of file and share events. A
  native transport can be built on the webhook event stream plus a push
  provider (for example ntfy/UnifiedPush).
- If the client depends on Google Play Services for push, the "no Google
  dependency" principle in `VISION.md` is violated; record an explicit decision
  if that trade-off is chosen.

## Features deliberately deferred

- **E2E encrypted folders**: encryption is implemented in WebCrypto in the web
  client. A native client needs a separate crypto implementation and key
  handling; not in the MVP.
- **Office/document editing**: filex routes these to a web editor or apps; the
  mobile MVP can open a browser view, not implement an editor.
- **Camera upload**: explicitly out of scope for this MVP.

## Testing constraints

- Never run destructive sync tests against the production `f.mgr.sh` tree.
- Use a dedicated test storage or a disposable test folder, and a token limited
  to that folder.
- A local filex instance (Docker or binary) is preferred for CI integration
  tests; pin the same release as the compatibility baseline.
