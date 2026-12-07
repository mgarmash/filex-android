# T-19 Integration tests against a disposable filex v0.62.1

Epic: #6 (NFR-6), validates #1, #3, #4. Requirements: NFR-6, NFR-9.
Scenarios: A-1…A-6, A-9, A-10 end to end. Depends on: T-05, T-06, T-10.
The script part can land as soon as T-01 is merged.

## Scope

- `scripts/filex-test-server.sh start|stop|env` (bash, `set -euo pipefail`):
  runs `ghcr.io/brf-tech/filex:slim-v0.62.1` as container
  `filex-it-<port>` on `127.0.0.1:<port>` (default 15212, `FILEX_IT_PORT`),
  temp data and files dirs under `${TMPDIR:-/tmp}/filex-it-<port>/`,
  `-m 384m`, env `FILEX_LISTEN=:5212 FILEX_DATA_DIR=/data
  FILEX_PUBLIC_URL=http://127.0.0.1:<port> FILEX_ADMIN_EMAIL=admin@local
  FILEX_ADMIN_PASSWORD=<random> FILEX_SECRET_KEY=<random 64 hex>
  FILEX_DEFAULT_STORAGE_DRIVER=local FILEX_DEFAULT_STORAGE_PATH=/srv/files
  FILEX_UPDATE_CHECK=0` (optionally `FILEX_PUSH_HOSTS`), waits for
  `/healthz`, logs in, mints an API token with
  `POST /api/tokens {"label":"it","scopes":"read,write,delete"}` (scopes are
  comma-separated) and writes `FILEX_IT_URL`, `FILEX_IT_TOKEN`,
  `FILEX_IT_ADMIN_PASSWORD` to `${TMPDIR:-/tmp}/filex-it-<port>/env`
  (mode 0600). `env` prints `export …` lines for `eval`. The default storage
  is named `Files`.
- Gradle: API contract tests in an `integrationTest` source set + task in
  `:core:api`; end-to-end sync tests in `:core:data` (because `ApiRemoteFs`
  lives there) as a separate `integrationTest`-named test task or a JUnit
  category excluded from `testDebugUnitTest`. A root task `integrationTest`
  depends on both. Tests are skipped
  (`Assume`) when `FILEX_IT_URL` is unset; they never run against a URL whose
  host is not `127.0.0.1`/`localhost` (hard guard: production safety).
  Each test works in a fresh folder `Files://it-<uuid>`.
- API contract tests: every `FilexApi` method once against the real server
  (incl. staged 9 MiB upload + resume after aborting between chunks,
  `expect` 412, Range resume, 404, changes cursor, share create/list/revoke →
  public `/api/public/s/<token>` returns 410, desktop hand-off: complete with
  a session then exchange).
- Sync end-to-end: A-1, A-2, A-3, A-4, A-5 (cancel mid staged upload, rerun),
  A-9 (stop the container mid-run → run fails, no deletes; start again →
  completes), A-10 (rename the pin root on the server).
- CI `.github/workflows/integration.yml`: on PRs touching `core/**` and on
  `main`: `scripts/filex-test-server.sh start`, `eval $(… env)`,
  `./gradlew integrationTest`, always `stop`; upload reports.

## Acceptance

- Locally: `scripts/filex-test-server.sh start && eval "$(scripts/filex-test-server.sh env)" && scripts/gradlew-locked integrationTest` green.
- CI integration workflow green.
