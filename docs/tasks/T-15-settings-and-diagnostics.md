# T-15 Settings, diagnostics and about/licenses

Epic: #6. Requirements: FR-8, NFR-3, NFR-7, NFR-9. Depends on: T-07; the
sync/notification sections need T-11/T-13 (add their rows when those land,
or wire to the existing `SettingsStore` keys which already exist from T-04).

## Scope

- More tab: Account card (email, server URL, server release), Shares,
  Notifications, Settings, About.
- Settings screen sections:
  - Account: server URL (read-only), signed in as, server version, "Sign out"
    (T-07 flow).
  - Sync: interval (15 min / 30 min / 1 h / 6 h / Manual only), "Wi-Fi only",
    "Only while charging", parallel transfers (1-4). Changing them
    re-schedules `SyncAllWorker`.
  - Storage: offline copies size, view cache size + limit (256 MiB / 1 GiB /
    4 GiB) + "Clear cache", thumbnails cache "Clear".
  - Notifications: link to T-13 screen section.
  - Appearance: theme System/Light/Dark.
  - Diagnostics: "Export diagnostic report".
- Diagnostic report (`DiagnosticsRepository`): a `.txt` written to
  `cacheDir/diag/` and sent with `ACTION_SEND` through the FileProvider:
  app version/build type, Android version/device model, server URL host and
  release, account email **masked** (`m***@example.com`), settings values,
  WorkManager job states, per-pin status/last run summary/issue counts,
  transfer queue summary (counts and states, no URIs), last 500 `log_events`.
  Never: token, session, PIN, password, verifier/code, `Authorization`
  headers, file contents, `content://` URIs. A `Redactor` applied to every
  line (regexes for bearer tokens, 64-hex tokens, `pin=`, `code=`, `token=`).
- App logger (`:core:data` `AppLog`): `d/i/w/e(tag, msg, throwable?)` →
  Logcat in debug only + `log_events` (warning and above in release),
  messages passed through `Redactor` first.
- About: app version, server release, license (MIT), source link
  `https://github.com/mgarmash/filex-android`, "Open-source licenses" screen
  reading the `licensee` JSON artifact (`app/build/generated/...` copied into
  assets at build time) as a list name · license · URL.

## Tests

- `Redactor` against a corpus containing a real-looking token, `Bearer x`,
  share PIN URLs, codes; report generation with seeded DB contains none of
  the secrets and does contain the expected sections.
- Settings changes update DataStore and re-enqueue periodic work
  (`work-testing`).

## Acceptance

- Manual: export a report after a sync and check it by eye for secrets
  (record in PR). CI green.
