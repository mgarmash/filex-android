# ADR-0002: Authentication and token storage

Status: accepted (2026-12-07). Covers FR-1, NFR-3, scenario A-8.

## Context (verified against filex v0.62.1, see FILEX-API-NOTES.md)

- Every API call accepts `Authorization: Bearer <token>`; both an API token and
  a session token work there.
- Session tokens (`POST /api/auth/login`) live 12 hours
  (`internal/auth/drivers/local/local.go: SessionTTL`). Not suitable as the
  app's long-lived credential.
- API tokens do not expire unless created with `expires_in_days`.
- filex ships a browser hand-off for its desktop app (PKCE, RFC 7636). It works
  for any client that can receive the `filex://auth` deep link, and it supports
  every sign-in method the server has (password, TOTP, OIDC, passkeys).
  Verified end to end against a local v0.62.1:
  1. App: `state = b64url(24 random bytes)`, `verifier = b64url(32 random bytes)`,
     `challenge = b64url(sha256(verifier))` (base64url, no padding).
  2. App opens `<server>/admin/login?desktop_state=<state>&desktop_challenge=<challenge>`
     in a Custom Tab.
  3. The person signs in however the server allows; the SPA calls
     `POST /api/auth/desktop/complete` itself and navigates to
     `filex://auth?state=<state>&code=<code>`; the page also shows the code for
     manual entry.
  4. App: `POST /api/auth/desktop/exchange {"state","code","verifier"}` (no auth)
     → `200 {"token","email"}`. The token is an API token, kind `user`,
     source `desktop`, scopes `read,write,delete,comments:rw` (capped by the
     account's role), label `filex desktop - <navigator.platform>`, no expiry.
  The code lives at most 10 minutes and works once.
- `POST /api/tokens` (session only) takes `scopes` as a **comma-separated**
  string (`"read,write,delete"`, optionally `root:<storage>://<folder>`).

## Decision

Two sign-in paths, both ending with an API token:

1. **Sign in with browser** (default, recommended). Implements the hand-off
   above. The app registers an intent filter for `filex://auth` on a dedicated
   `AuthCallbackActivity` (`launchMode="singleTask"`, `exported="true"`,
   `android:autoVerify` not applicable). A pending attempt
   (`state`, `verifier`, server URL, created-at) is stored in DataStore so it
   survives process death while the browser is in front. A callback whose
   `state` does not match the pending attempt is ignored. The waiting screen
   also has a "Enter code" field for the manual fallback.
2. **Paste an API token** (advanced): for people who want a folder-confined
   (`root:`) or read-only token created in the web UI under
   *Connections → API keys*.

Validation before saving (both paths): `GET /healthz` (reachability),
`GET /api/capabilities` (server version; ADR-0006), `GET /api/auth/me` with
the token (identity: `user.email`, `user.username`, `user.locale`). A token is
saved only when `me` answers 200.

A **session** is used for exactly one thing: registering a Web Push device
(ADR-0005), because filex refuses API keys there (`403 session_required`).
The session token is obtained on demand from `POST /api/auth/login`
(email/username, password, `totp`), used for that one request, held only in
memory and never persisted. The app never calls `/api/auth/logout` with it
(the server would forget the push device).

### Token storage

- `TokenStore` in `:core:data`: an AES-256-GCM key generated in the
  `AndroidKeyStore` (alias `filex_token_key`, `setUserAuthenticationRequired(false)`,
  `setRandomizedEncryptionRequired(true)`), the ciphertext + IV kept in a
  dedicated Preferences DataStore file `secure.preferences_pb`.
- `android:allowBackup="false"`, `android:fullBackupContent="false"` and
  `android:dataExtractionRules` excluding everything (cloud backup and device
  transfer). Pins are therefore never restored from a backup (FR-4).
- If the key is unusable (e.g. after a restore onto another device), the token
  read fails cleanly → the app shows the re-auth screen (A-8 path).

### Signing out (FR-1)

Cancel all WorkManager work, delete the token and the Keystore key, clear
DataStore, drop the Room database, delete `filesDir/pins`, `cacheDir/*`, the
Coil caches and pending upload bookmarks. Best effort `DELETE /api/files/upload/{id}`
for open staged sessions first (ignore failures). Server-side, the API token
stays valid; the sign-out screen says so and links to the web UI's API keys
page (`<server>/drive/` → Connections) so the person can revoke it.

### Invalid or revoked token (A-8)

Any `401` from the API puts the account in `AuthState.Reauthenticate`: all
workers stop and do not retry (`Result.failure()`), the UI shows a banner and
a "Sign in again" flow pre-filled with the server URL. Pins, baseline and
queued transfers are kept, so after re-auth with the same account the next
sync is incremental. Re-auth with a *different* account (different `user.id`)
is refused with a message: sign out first.

### TLS (FR-1, NFR-3)

- Default system trust. `network_security_config.xml` trusts `system` and
  `user` certificate anchors, so a self-hosted server with a private CA works
  after the person installs that CA in Android settings (documented in
  `docs/INSTALL.md`). Cleartext HTTP is allowed only for `localhost`,
  `127.0.0.1` and `10.0.2.2` (emulator) and only in the debug build.
- A TLS failure is shown with the certificate subject/issuer and the reason;
  there is no "continue anyway" button. No certificate pinning in the MVP.

## Consequences

- Works with every sign-in method the server supports, without the app ever
  seeing a password (except the optional push registration).
- The hand-off uses the server's "desktop" door; the token is labelled as a
  desktop pairing in the web UI. Acceptable for the MVP; recorded here.
