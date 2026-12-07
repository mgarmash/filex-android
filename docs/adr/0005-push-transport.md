# ADR-0005: Notification delivery ("push") transport

Status: accepted (2026-12-07). Covers FR-7, scenario A-7. Resolves
REQUIREMENTS open question 4. Required by epic #5 before coding.

## Facts (filex v0.62.1, verified)

- Every event is a row in the person's **bell**:
  `GET /api/notifications?unread=&limit=&offset=` → `{items,total,limit,offset}`,
  item `{id, event, severity, title, body, meta, target?, opens, created_at, read_at?}`;
  `GET /api/notifications/unread-count` → `{count}`;
  `POST /api/notifications/{id}/read`, `POST /api/notifications/read-all`.
  These work with an **API token** (verified).
- `target` = `{kind: file|dir|share|trash|app|none, storage, path, id}`;
  absent target = `none`. Clients must treat unknown kinds as `none`.
- filex has **Web Push** (RFC 8030/8291/8292, VAPID): the server pushes each
  registered device an encrypted payload `{v, id, title, body, tag, icon?, open?, renotify?}`
  when a bell row is written. Registration
  `POST /api/notifications/push/subscriptions {endpoint, keys:{p256dh,auth}, label}`
  is **session-only** (`403 session_required` for API keys). Endpoints are
  accepted only for the browsers' push services unless the operator lists more
  hosts in `FILEX_PUSH_HOSTS`. Push needs `FILEX_SECRET_KEY` (f.mgr.sh has it).
- There is no FCM integration and no mobile push API in filex.
- Routine file activity (`file.uploaded`, `file.updated`, `file.moved`,
  `file.trashed`, `file.deleted`) is addressed to **the person who did it** —
  i.e. the phone's own sync uploads create bell rows for the same person.

## Options considered

| Option | Google-free | Real time | Server changes | Verdict |
| --- | --- | --- | --- | --- |
| A. Poll the bell with WorkManager | yes | no (≥15 min, Doze-deferred) | none | **baseline, always on** |
| B. UnifiedPush distributor (e.g. ntfy app) as a Web Push endpoint for filex's existing Web Push | yes | yes (distributor-dependent) | config only: `FILEX_PUSH_HOSTS=<distributor host>` | **optional accelerator** |
| C. filex webhooks → own relay → ntfy | yes | yes | a relay service to run + webhook config | rejected: extra service, webhook payload is instance-wide not per-person |
| D. FCM | no | yes | no server support at all | rejected (VISION principle 5) |

## Decision

**A + B, with one pipeline.** A push is only a *wake-up*; the bell is the
source of truth.

```
WorkManager periodic (15 min, CONNECTED)  ┐
App in foreground (every 30 s)            ├─► NotificationSync.run() ─► GET /api/notifications?unread=true&limit=50
UnifiedPush message (decrypted payload)   ┘        filter (categories, actor == me, kind)
                                                   dedupe (row id > lastSeenId; shown ids set)
                                                   batch  (> 3 new in one run → one summary)
                                                   post Android notifications (one channel per category)
```

- `lastSeenId` starts at the newest row id at sign-in, so history is never
  replayed (same rule as filex's own push).
- Categories (each an Android notification channel and a toggle in settings):

  | Category | Events | Default |
  | --- | --- | --- |
  | Incoming files | `drop.received` | on |
  | Comments | `comment.added` | on |
  | Problems | `file.upload_failed`, `file.infected` | on |
  | Shares | `share.created` | off |
  | My file activity | `file.*` routine events | **off** (they are mostly this phone's own sync) |
  | Server | every other event (admin broadcasts: `update_available`, replica, apps…) | on |
  | Sync (local) | conflicts, errors, "N files updated in <pin>" from the local engine | on (conflicts/errors), changes off |
  | Transfers (local) | finished/failed background uploads/downloads started by the user | on |

- Tap → deep link (`DeepLink` route) by `target.kind`: `file` → the parent
  folder with the file selected (and its details sheet); `dir` → the folder;
  `trash` → the parent folder with a snackbar "This item is in the server
  trash" plus *Open in browser*
  (`<server>/drive/explore?select=<storage>://<path>#.trash`); `share` → the
  share page `<server>/s/<id>` in the browser; `app`/`none` → the
  notifications screen. Opening marks the row read (`POST …/{id}/read`).
- **UnifiedPush (optional, off by default)**: in Settings → Notifications →
  *Instant notifications*: pick a distributor (UnifiedPush connector), receive
  the endpoint and Web Push keys from the connector, ask for password (+TOTP)
  once to get a session, `GET /api/notifications/push` (must be `available`),
  `POST …/push/subscriptions` with label `filex Android · <device model>`,
  discard the session. A `push_endpoint_refused` answer shows: "Your server
  does not accept this push service. The operator must add `<host>` to
  `FILEX_PUSH_HOSTS`." On every message → enqueue `NotificationSync` as
  expedited work. Unregister on sign-out: needs a session, so it is best
  effort (the device is listed in the web UI and can be removed there; filex
  forgets endpoints that answer 404/410).
- Without a distributor app or with the toggle off, option A alone delivers;
  limits are documented in `docs/INSTALL.md`: up to ~15 min while idle, longer
  in deep Doze, nothing after a force-stop until the app is opened again.

## Consequences

- No Google dependency anywhere (FR-7, VISION 5).
- Works against a stock server with zero configuration (polling); instant
  delivery needs one env var on the server and a distributor app on the phone.
- For f.mgr.sh: add `FILEX_PUSH_HOSTS: ntfy.sh` (or the self-hosted ntfy host)
  to `p50-infra/ansible/playbooks/templates/filex-compose.yml.j2` — an
  operator action outside this repository, tracked in T-14.
