# T-14 Instant notifications through UnifiedPush (optional transport)

Epic: #5. Requirements: FR-7. Scenario: A-7 (instant). Depends on: T-13.

## Goal

ADR-0005 option B: a phone with a UnifiedPush distributor app (e.g. ntfy)
gets filex notifications within seconds, still without Google services.
Polling stays as the safety net.

## Scope

- Dependency `org.unifiedpush.android:connector` (Apache-2.0, latest stable
  3.x published ≥ 7 days ago; add to the catalog and `docs/DEPENDENCIES.md`).
  Read the library README for the 3.x API (`UnifiedPush.register`,
  `PushService.onNewEndpoint(PushEndpoint)`, `onMessage(PushMessage)`,
  `onUnregistered`, `onRegistrationFailed`, Web Push keys in
  `PushEndpoint.pubKeySet`; messages arrive decrypted).
- Settings → Notifications → "Instant notifications" switch (off by default):
  1. No distributor installed → explain and link to the UnifiedPush
     distributors page (`https://unifiedpush.org/users/distributors/`).
  2. Several → `UnifiedPush.tryUseCurrentOrDefaultDistributor` or let the
     person choose (library helper dialog).
  3. Ask for the account password (+ TOTP field shown on
     `TotpRequiredException`) in a dialog that explains why ("filex lets only
     a signed-in session register a push device; the password is used once
     and not stored"). `passwordLogin` → session (memory only).
  4. `pushStatus(session)`: not `available` → show `reason`
     (`disabled`, `no_secret_key`, `key_unreadable`).
  5. Register with the distributor passing filex's VAPID `public_key` as the
     VAPID key; on `onNewEndpoint` → `pushSubscribe(session, url, p256dh, auth,
     "filex Android · <Build.MANUFACTURER> <Build.MODEL>")`.
     `push_endpoint_refused` → message naming the endpoint host and
     `FILEX_PUSH_HOSTS`. Store `unifiedPushEnabled`, distributor, endpoint
     hash, device id, registeredAt.
  6. Drop the session reference.
- `onNewEndpoint` later (endpoint rotated) → the app needs a session again:
  post a notification "Tap to re-enable instant notifications".
- `onMessage` → enqueue `notif-now` (expedited). Never show the raw payload.
- Switch off / sign-out: `UnifiedPush.unregister`; server-side device stays
  until removed in the web UI (say so) — no session is available then.
- Status line: "Instant via <distributor>, registered <date>" or "Polling
  every 15 min".
- `docs/INSTALL.md` section "Instant notifications": install ntfy from
  F-Droid, operator sets `FILEX_PUSH_HOSTS=ntfy.sh` (or their ntfy host).

## Operator follow-up (outside this repo, lead/owner only)

For f.mgr.sh add `FILEX_PUSH_HOSTS: ntfy.sh` to
`p50-infra/ansible/playbooks/templates/filex-compose.yml.j2` and redeploy.
Implementation agents must **not** change production infrastructure.

## Tests

- Unit: registration state machine with fakes (no distributor, refused
  endpoint, TOTP required, success stores state); `onMessage` enqueues work.
- Integration (manual, local test server started with
  `FILEX_PUSH_HOSTS=ntfy.sh` and a ntfy distributor on the device/emulator):
  `POST /api/notifications/push/test` with the admin session → notification
  appears within seconds with the app killed.

## Acceptance

- Unit tests green; CI green; manual result recorded in the PR (or "not
  verified: no distributor available" — then the lead verifies on the
  owner's phone).
