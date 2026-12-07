# ADR-0006: Server compatibility baseline

Status: accepted (2026-12-07). Covers NFR-9. Resolves REQUIREMENTS open
question 5.

## Decision

- **Baseline release: filex v0.62.1** — what `https://f.mgr.sh/api/capabilities`
  reports today (`"release":"v0.62.1"`, commit `33da87c1`). Every contract test
  and integration test runs against the Docker image
  `ghcr.io/brf-tech/filex:slim-v0.62.1`.
- The OpenAPI document is vendored from the tag:
  `docs/api/openapi-v0.62.1.json` (from `backend/internal/api/openapi.json` at
  `v0.62.1`). It covers `/api/files` and `/api/ai`; auth, tokens, shares list
  and notifications are documented in `docs/FILEX-API-NOTES.md` from the
  source and from live verification.
- The client reads `GET /api/capabilities` at sign-in and on every app start
  (cached in DataStore): `release` (e.g. `v0.62.1`), `version`,
  `chunk_size`, `max_upload_size`, `share_max_ttl_days`, `search_enabled`,
  `versions`. Settings → About shows "Server: filex v0.62.1".
- Older or newer servers are allowed. A release below v0.62.0 shows a one-time
  warning ("tested with filex v0.62.1"). Degradation rules, all from the
  desktop client's behaviour:
  - `action=changes` answers `501` or no cursor → always walk.
  - `upload/begin` answers `404`/`501` → multipart upload instead (no resume).
  - `expect` ignored by an old server → unconditional write (no worse).
  - Missing optional fields → defaults; unknown fields ignored
    (`ignoreUnknownKeys`).
- Bumping the baseline is a PR that re-vendors the OpenAPI file, changes the
  Docker tag in `scripts/filex-test-server.sh` and CI, and passes the
  integration suite.
