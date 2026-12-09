# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- The Android DocumentsProvider now exposes one root per signed-in filex
  account. Document ids from v0.1 are accepted as compatibility aliases when
  they identify exactly one migrated pin, but tree access granted to the old
  single "pins" root may need to be re-granted in the Android Files app after
  upgrading.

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

[0.1.0]: https://github.com/mgarmash/filex-android/releases/tag/v0.1.0
