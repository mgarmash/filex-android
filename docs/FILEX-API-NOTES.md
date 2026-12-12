# filex API notes

Verified on 2026-12-07 against the `BRF-Tech/filex` source at tag **v0.62.1**
(commit `33da87c1`, the release `https://f.mgr.sh/api/capabilities` reports)
and a live local `ghcr.io/brf-tech/filex:slim-v0.62.1` container. The vendored
OpenAPI document is `docs/api/openapi-v0.62.1.json` (it covers `/api/files`
and `/api/ai`, not auth, tokens, `/api/shares` or notifications). Compatibility
policy: ADR-0006.

## Server facts

- Development deployment: `https://f.mgr.sh` (filex behind nginx), release
  v0.62.1, one local storage, password sign-in only
  (`GET /api/auth/methods` → `{"password":true,"recovery":false,"sso":[]}`),
  `share_max_ttl_days` 7. Web app under `/drive/`, admin under `/admin/`.
- `GET /healthz` → `{"status":"ok"}` (no auth).
- `GET /api/capabilities` (no auth needed; richer with auth): `release`
  (`"v0.62.1"`), `version`, `commit`, `chunk_size` (8388608),
  `max_upload_size`, `upload_limit_mb`, `share_link_max_days`,
  `share_max_ttl_days`, `search_enabled`, `versions`, `thumbs{…}`,
  `storage{<id>:{read,write,delete,mkdir,move,copy,range,…}}`.
- There is no `/api/version` and no `/openapi.json` on the server.
- WebDAV at `/dav/` (Basic auth) exists; the app does not use it.

## Authentication

- Every call: `Authorization: Bearer <token>`; session and API tokens both work.
- Error envelope: `{"error": "<code or text>", "message"?: "<sentence>", "code"?: "<CODE>"}`;
  bad token → `401 {"error":"unauthorized"}`.
- `POST /api/auth/login {"email","password","totp"}` → `{"token"}` (session,
  12 h). TOTP needed → error body with `"totp_required": true`; bot check →
  body with a `captcha` field; multi-tenant hand-off → `{"handoff":{origin,code}}`.
- `GET /api/auth/me` → `{user:{id,email,username,display_name,role,locale,…}, permissions:[…], …}`.
- `POST /api/tokens` (session only): `{"label", "scopes": "read,write,delete", "expires_in_days"?}`
  — scopes are **comma-separated** (a space-separated string is refused with
  `scope_unknown`); `root:<storage>://<folder>` confines. Answer `201
  {"token": "<64 chars, shown once>", "row": {...}}`.
- Browser hand-off (the desktop flow; full description in ADR-0002):
  `<server>/admin/login?desktop_state=<s>&desktop_challenge=<b64url(sha256(verifier))>`
  → SPA `POST /api/auth/desktop/complete` → `filex://auth?state=&code=` →
  `POST /api/auth/desktop/exchange {"state","code","verifier"}` (no auth) →
  `{"token","email"}`. Verified: token kind `user`, source `desktop`, scopes
  `read,write,delete,comments:rw`, no expiry. Needs the account permission
  `access.desktop`.

## Files API

Paths are `<storage>://<rel>`; the storage root is `<storage>://`. The default
storage of a fresh server is named `Files`.

| Need | Request | Answer |
| --- | --- | --- |
| Storages | `GET /api/files/manager?action=index` (no path) | `{adapter, dirname, files, storages:[names], storage_info:[{name,read_only,perm}]}` |
| List a folder | `GET …?action=index&path=<dir>` | `{adapter, dirname, read_only, perm, files:[{path, basename, extension, type:"file"\|"dir", kind, size, last_modified (Unix ms), id, mime_type, thumb_url?, owner_*, last_actor_*}]}`; unknown folder → `404 {"error":"directory not found: …"}`. No pagination: the whole folder in one answer. |
| Changed since? | `GET …?action=changes&path=<dir>[&since=<cursor>]` | `{"changed": bool, "cursor": "<opaque>"}`; no `since` → `changed:true`; `501` on servers without it |
| New folder | `POST …?action=newfolder` JSON `{"path":"<parent>","name":"<name>"}` | listing of the parent |
| Delete (to trash) | `POST …?action=delete` JSON `{"path":"<parent>","items":[{"path":"<item>"}]}` | |
| Rename | `POST …?action=rename` JSON `{"path":"<parent>","item":"<item>","name":"<new>"}` | (Later) |
| Download | `GET …?action=download&path=<file>` with `Range: bytes=0-` | `206`, `Content-Range: bytes 0-(N-1)/N`; `bytes=K-` resumes (`206 bytes K-(N-1)/N`). Old servers may answer an unranged request with `202 {"state":"preparing"}` — never treat a body as the file unless its length is the listed size. |
| Thumbnail | `thumb_url` from the listing: `/api/files/thumb/<id>?exp=…&sig=…&v=…` (pre-signed, no auth header needed) | image |
| Small upload | `POST …?action=upload` multipart: `path` (dir), optional `expect`, `file[]` (filename = name) | listing of the dir including the new row |
| Staged upload | `POST /api/files/upload/begin {"path","name","size","hash":"sha256:<hex>"}` → `{id, chunk_size, offset, state:"staging", total_size, expires_at}`; `PUT /api/files/upload/{id}` body + `Content-Range: bytes A-B/total` (A on the chunk grid) → `{offset, received, state}`; `GET /api/files/upload/{id}` → `{offset, state, complete, parts, …}` (the resume oracle); `POST /api/files/upload/{id}/commit[?expect=]` → `202 {op_id, node_id, path, transfer_state:"staged"}`; `GET /api/files/ops/{op_id}` → `{status:"ok"\|"failed"\|"partial"\|…}`; `DELETE /api/files/upload/{id}` aborts. Sessions expire after 24 h. | |
| Conditional write | `expect=none` (must not exist) or `expect=<size>:<last_modified>` (from the listing) | mismatch → `412 {"code":"PRECONDITION_FAILED","error":"the file changed on the server since it was listed"}` |
| Ops | `GET /api/files/ops/{id}` | `{id, kind, status, total, done, failed, error?}` |
| Quota | `GET /api/files/quota/me` | (Later) |

Media playback can therefore stream directly from the authenticated download endpoint on
v0.62.1 instead of download-then-play. Verified on the disposable local server: both a
middle range (`bytes=1024-2047`) and a suffix/open-ended range return `206` with
`Accept-Ranges: bytes`, the matching `Content-Range`, and exactly the requested payload.
Capabilities also report `storage["1"].range: true`; the Android client currently treats
the v0.62.1 compatibility contract as sufficient and surfaces a playback error if an
older/incompatible server cannot stream.

`mime_type` is a server sniffing result rather than a plain extension lookup: it may carry
parameters (verified `text/plain; charset=utf-8`) and may be missing or generic. Clients
must normalise it before using it in an Android intent and keep an extension fallback.

Deletes go to the server trash (`.filex-trash`), restorable from the web UI.

## Shares

- Create: `POST /api/files/share {"path", "password"?: true, "expires_at"?: RFC3339, "max_downloads"?: int}`
  → `{share:{id, token, url, kind, path, filename, has_pin, password_pin?, expires_at, max_downloads}, expiry_clamped, download_command, …}`.
  The server clamps expiry to `share_max_ttl_days` (7 on f.mgr.sh) and says
  `expiry_clamped: true`. `password_pin` is returned only once.
- Mine: `GET /api/shares?limit=&offset=&active=true` →
  `{items:[{share:{id, token, has_pin, expires_at, max_downloads, download_count, state, kind, created_at}, node_path, storage_name, url}], total}`.
- Revoke: `DELETE /api/files/share/{id}` → `{"ok":true}`; the public link then
  answers `410` (`/api/public/s/<token>`).
- Public page: `<server>/s/<token>`.

## Notifications

- Bell (API token OK): `GET /api/notifications?unread=&limit=&offset=` →
  `{items:[{id, event, severity, title, body, meta, target?, opens, created_at, read_at?}], total}`;
  `GET /api/notifications/unread-count` → `{count}`; `POST /api/notifications/{id}/read`;
  `POST /api/notifications/read-all`.
- `target`: `{kind: file|dir|share|trash|app|none, storage?, path?, id?}`;
  absent = none; unknown kinds = none.
- Routine file events are addressed to the person who did them, so this
  phone's own uploads create rows for the same person.
- Web Push (session only; API keys get `403 session_required`):
  `GET /api/notifications/push` → `{available, reason, public_key (VAPID), devices}`;
  `POST /api/notifications/push/subscriptions {endpoint, keys:{p256dh,auth}, label}` → `201` device;
  only browser push hosts unless `FILEX_PUSH_HOSTS` lists more. Payload
  `{v, id, title, body, tag, icon?, open?, renotify?}`. Details: ADR-0005.

## Sync-relevant behaviour

- `changes` answers a boolean per folder subtree, not a list of paths; a sync
  run that sees `changed` walks.
- Listings carry size and `last_modified`, no content hash. Change detection
  is size + mtime against the baseline; a suspected conflict is settled by
  downloading the server copy and comparing bytes (desktop rule).
- The desktop engine's rules are the reference and are ported (ADR-0004).

## Not used in the MVP

E2E vault routes, AI/MCP routes, plugins, tags, comments (read only through
the bell), versions, trash UI, WebSocket live updates (`/api/files/ws-ticket`).

## Testing constraints

- Never run destructive tests against `f.mgr.sh`. Read-only browsing there is
  fine for manual checks.
- Use `scripts/filex-test-server.sh` (T-19): a disposable local v0.62.1 with
  its own admin and token.
