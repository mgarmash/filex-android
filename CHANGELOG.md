# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.4.1] - 2026-12-11

### Added

- In-app self-update: the app checks public GitHub Releases for stable
  updates, downloads over unmetered networks, verifies SHA-256, package
  identity, versionCode and signer-certificate continuity, and hands off to
  the system installer only after re-verification. No silent installs, no
  downgrades, no dev/prerelease channels.
- Turkish localization (machine-assisted, pending native review) with a
  contributor guide in `docs/LOCALIZATION.md` and mirror-completeness tests
  enforced for every locale.
- In-app language picker in Settings, in addition to the Android 13+
  per-app language support.

## [0.4.2] - 2026-12-11

### Fixed

- Downloaded update APKs now live in private non-cache storage, so system or
  vendor "cleaner" tools (notably MIUI/HyperOS installer cleanup) can no
  longer delete them before installation; artifacts left by older versions
  are migrated and bounded cleanup prevents storage growth.

### Added

- The update flow now logs verification outcomes and shows a persistent,
  reason-specific status when a downloaded update becomes invalid, instead
  of only a transient toast.

## [0.4.3] - 2026-12-12

### Changed

- No user-facing changes. This patch release exists to validate the in-app
  self-update path end to end after the 0.4.2 update-storage fix.

## [0.4.4] - 2026-12-12

### Fixed

- Self-update install handoff now uses the canonical hyphenated APK MIME type
  (`application/vnd.android.package-archive`); the previous unhyphenated type
  matched no installer on real devices, so every install tap failed and was
  misreported as an untrusted download.
- If the system installer cannot be started, the app now says so explicitly
  instead of claiming the download is missing or untrusted.

## [0.4.5] - 2026-12-12

### Changed

- No user-facing changes. Patch release validating the repaired in-app
  self-update path end to end (0.4.4 -> 0.4.5).

## [0.4.6] - 2026-12-12

### Added

- Periodic background check for stable updates (roughly daily, preferring
  unmetered networks): when a new release exists, a low-importance
  notification deep-links into Settings -> App updates. Downloads remain an
  explicit user action; can be turned off in the updates settings.

## [0.4.7] - 2026-12-12

### Fixed

- Notifications screen header: single-line title with ellipsis at any font
  scale; "mark all read" and notification settings moved into the overflow
  menu instead of a giant text button squeezing the title into mid-word wraps.
- Consistent top inset across all shell screens: the shell consumes the
  status-bar inset exactly once, so content starts at the same compact offset
  on every tab and drill-in screen (no more empty void on the Servers home).

## [0.5.0] - 2026-12-12

### Added

- In-app file previews: text/code/logs in a scrollable monospace viewer with
  copy support, JSON with validation and pretty-printing, rendered Markdown
  with a raw-source toggle, and zoomable images. Files open inside the shell
  with "open with external app" and share always available as fallback.
- PDF preview using the platform PdfRenderer — lazy fit-width pages, page
  indicator, background rendering, no new dependencies.
- In-app audio/video playback on Media3, streaming-first through the
  authenticated filex download API with HTTP range requests (no full download
  wait for large media); pinned/offline copies are preferred when present.

## [Unreleased]

## [0.3.0] - 2026-12-11

### Added

- Favorites: starring a file or folder is a lightweight bookmark; offline sync
  is a separate per-favorite toggle. Existing pins migrate to offline-enabled
  favorites without re-downloading.
- Star toggles directly in browse file/folder rows.
- In the More screen, each account drills down into its own notifications,
  shares, rename, re-authentication and sign-out management.

### Changed

- The active-account concept is removed: the Servers home no longer marks any
  account as active, and notifications/shares are per-server destinations.
- The Favorites tab is a clean server-grouped list: rows carry only the
  offline toggle and star icons; cache size and reset controls live in the
  general settings.
- Single-server setups open that server's storages directly; the bottom
  navigation bar stays visible on every screen.

## [0.2.0] - 2026-12-09

### Added

- Multi-server support: several filex accounts signed in simultaneously, each
  with isolated credentials, data, pins, transfers, notifications and sync.
- Servers home screen: hierarchy of servers, their storages and drill-down
  into files.
- Per-account roots in the Android DocumentsProvider (Files app), with legacy
  document-id aliases accepted only when they resolve unambiguously.
- Two-server integration test coverage: same remote paths on both servers,
  concurrent syncs and transfers, stopped-server recovery, per-account
  re-authentication and selective sign-out.

### Changed

- All background work (pin sync, transfers, notification polling) is scoped
  per account and validated against durable rows; no global or active-account
  fallback exists.
- UnifiedPush instances are per account; the migrated account keeps the
  existing registration.
- On upgrade from v0.1.x, all existing data migrates in place to the legacy
  account: pins, mirrors, baselines, transfer queue and notification state are
  preserved; re-authentication is not required.

## [0.1.0] - 2026-12-08

### Added

- Initial MVP release of the native Android client for filex v0.62.1.
- Server onboarding with browser sign-in using the filex desktop PKCE hand-off,
  manual API-token sign-in, server-version detection and private-CA guidance.
- Offline-first storage and folder browsing with file details, thumbnails,
  folder creation, deletion to the server trash, pull-to-refresh and cached
  offline state.
- Downloads, uploads, save-as and share-in transfers with progress, cancel,
  retry, resumable staged uploads and a durable WorkManager queue.
- Offline pins for files and folders, including local access, cache eviction
  and pin status.
- Two-way synchronization of pinned folders following the filex sync rules:
  first-run union merge, delete propagation, edit-versus-delete protection,
  conflict copies and resumable checkpoints.
- Access to pinned content through the Android DocumentsProvider.
- Share-link creation with expiry, download limit and PIN options, plus link
  copying, sharing, listing and revocation.
- filex notifications with in-app history, category settings, deep links,
  polling delivery and optional instant delivery through UnifiedPush/ntfy.
- Settings, diagnostics export, dependency licenses, English and Russian UI
  strings, dynamic type support and accessibility labels.

[0.5.0]: https://github.com/mgarmash/filex-android/releases/tag/v0.5.0
[0.4.7]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.7
[0.4.6]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.6
[0.4.5]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.5
[0.4.4]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.4
[0.4.3]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.3
[0.4.2]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.2
[0.4.1]: https://github.com/mgarmash/filex-android/releases/tag/v0.4.1
[0.3.0]: https://github.com/mgarmash/filex-android/releases/tag/v0.3.0
[0.1.0]: https://github.com/mgarmash/filex-android/releases/tag/v0.1.0
