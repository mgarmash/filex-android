# T-02 API client core: model, auth, browse, download

Epic: #1. Requirements: FR-1, FR-2, FR-3 (download), NFR-3, NFR-9.
Scenarios: A-8, A-9 (client side). Depends on: T-01. Parallel with T-03, T-04.

## Goal

`:core:model` types and the first half of `FilexApi` (docs/ARCHITECTURE.md)
in `:core:api`, implemented over OkHttp + kotlinx.serialization, fully tested
with MockWebServer. No Android dependency.

## Scope

- `:core:model`: `RemotePath` (port of filex `backend/internal/cliclient/path.go`:
  `parse` requires `storage://`, trims `/`, rejects any `..` segment,
  `path.Clean` semantics, root = `storage://`), `EntryType`, `RemoteEntry`,
  `ServerInfo`, `Account`. Tests for parse/print/parent/child including
  `a://`, `a:///x/`, `a://x/../y` (rejected), `noscheme` (rejected), unicode names.
- `:core:api`:
  - `FilexClient.Config`, base URL normalisation (tests: `f.mgr.sh` →
    `https://f.mgr.sh`; `https://h/filex/` → `https://h/filex`), OkHttp
    builder exactly as ARCHITECTURE.md (timeouts, ping, interceptors).
  - Error mapping: `FilexApiException`, `UnauthorizedException` (401),
    `NotFoundException` (404), `PreconditionFailedException` (412),
    `TotpRequiredException` (body has `"totp_required": true`),
    `CaptchaRequiredException` (body has a non-empty `captcha` field).
  - Endpoints in this task: `health`, `capabilities` (map `release`,
    `version`, `chunk_size`, `max_upload_size`, `share_max_ttl_days`,
    `search_enabled`; missing → defaults), `me` (`user.id`, `user.email`,
    `user.username`, `user.locale`), `exchangeDesktopCode`
    (`POST /api/auth/desktop/exchange` JSON `{state, code, verifier}` without
    Authorization → `token`), `passwordLogin` (`POST /api/auth/login`
    `{email, password, totp}`; answer `{"token"}`; a `{"handoff":…}` answer →
    `FilexApiException(code="handoff_unsupported")` with a clear message),
    `storages` (`GET /api/files/manager?action=index` → `storages`),
    `list` (`action=index&path=`; map `files[]`: `path`, `basename`, `type`
    `file`/`dir`, `size`, `last_modified`, `id`, `mime_type`, `thumb_url`;
    also `read_only`), `changes` (`{cursor, changed}`; `501` or empty cursor →
    `ChangesResult.Unsupported`), `mkdir`, `delete` (bodies exactly as in
    FILEX-API-NOTES.md).
  - `download(path, expectedSize, offset, sink)`: send `Range: bytes=<offset>-`
    (offset 0 → `bytes=0-`); accept `200` only when offset == 0; accept `206`
    only if `Content-Range` is `bytes <offset>-<N-1>/<N>`; `416` with
    `bytes */0` and expectedSize ≤ 0 → empty file; anything else (incl. `202`
    "preparing") → error **before** any byte reaches the sink; declared total
    ≠ expectedSize → `SizeMismatchException` before any byte; body that ends
    short/long → `SizeMismatchException`. Streams in 64 KiB chunks, never
    buffers the whole body. Port of `cliclient/api.go DownloadSized`.
  - `PkceAttempt` helper (`.auth`): generates `state` (24 random bytes) and
    `verifier` (32 random bytes) as base64url without padding,
    `challenge = b64url(sha256(verifier))`, and
    `loginUrl(baseUrl) = "$baseUrl/admin/login?desktop_state=…&desktop_challenge=…"`.
    Test vector: verifier `dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk` →
    challenge `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM` (RFC 7636 B).
- Serialization: one `Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }`.
  DTOs are `internal`; public API exposes `:core:model` types.

## Tests (MockWebServer)

Each endpoint: request method/path/query/headers/body asserted; success
mapping; 401 → `UnauthorizedException`; 404; 500 with `{"error":"x","message":"y"}`
→ message `y`; unknown fields ignored; missing optional fields. Download:
200, 206 whole, 206 resume, 206 wrong window, 202 JSON, size mismatch declared,
short body, 416 empty file. Base URL with path prefix. Redaction: the debug
logging interceptor never prints the token (assert on captured log lines).

## Acceptance

- `scripts/gradlew-locked :core:model:test :core:api:test` green, CI green.
- `FilexApi` interface in code matches ARCHITECTURE.md for the methods above
  (later tasks add the rest; stubs `TODO()` are not allowed — leave the other
  methods out of the interface until T-05 adds them).

## Out of scope

Uploads, shares, notifications (T-05). Android code.
