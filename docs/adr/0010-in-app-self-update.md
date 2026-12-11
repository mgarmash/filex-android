# ADR-0010: In-app self-update from GitHub Releases

Status: accepted (2026-12-11). Covers issue #81 and extends ADR-0007 distribution.

## Context

Sideloading every build through `adb` is the owner's main release-loop pain.
GitHub Releases are already the distribution mechanism and contain
`filex-<version>.apk` plus `filex-<version>.apk.sha256`. The repository was
initially private, which would have made unauthenticated release lookup and
asset download impossible; the owner then made `mgarmash/filex-android`
public, so the updater deliberately uses the simple public API case and stores
no GitHub token in the app.

The repository also produces CI/debug development builds. They are not release
assets, use the `.debug` application-id suffix when built as debug APKs, and
may be signed differently. Treating them as update channels would either fail
late or weaken package/signature continuity.

## Decision

- The update channel is fixed to **stable GitHub releases**: drafts and
  prereleases are ignored. CI artifacts and `-dev` builds are not an update
  channel. A future preview channel needs a separate distribution decision.
- The app checks `GET /repos/mgarmash/filex-android/releases` unauthenticated
  and downloads assets through their GitHub API asset URLs with
  `Accept: application/octet-stream`. No GitHub credential is stored.
- Update checks are user-visible and lightweight: the user can always trigger
  one in Settings, and opening Settings triggers one automatic metadata check
  only when the current network is not metered. APK downloads are explicit and
  run as unique WorkManager work. By default they require an unmetered network;
  the user may allow metered downloads in Settings.
- A candidate must be a semantic-version upgrade and its Android
  `versionCode` must not be lower than the running build. A stable `x.y.z` is
  an upgrade from `x.y.z-dev` even when both map to the same ADR-0007
  versionCode; equal or lower releases are never offered.
- Only the exact release artifact pair `filex-<version>.apk` and
  `filex-<version>.apk.sha256` is accepted. The downloaded bytes must match
  the published SHA-256. The checksum protects transport integrity; it is not
  a substitute for signature verification.
- Before an install is offered, Android package metadata must show the same
  application id as the running app, the expected `versionCode` (never lower
  than the installed build) and exactly the same current signer certificate set.
  Package mismatches, version mismatches, signer mismatches and unreadable APKs
  are deleted and never shown as installable. The same verification is repeated
  immediately before launching the installer because cached files can
  disappear or become stale.
- Installation is delegated to the system package-installer intent. The user
  confirms or cancels there. The app never attempts a silent install. Android's
  unknown-apps permission is surfaced when required.
- Downloaded APKs live in app-private `cacheDir/updates/`; only the small
  metadata needed to resume the install prompt is stored in SettingsStore.

## Consequences

- The updater depends on the repository remaining public. If it becomes
  private again, checks fail honestly as server/API errors rather than falling
  back to embedded credentials or insecure mirrors.
- Debug CI builds with the `.debug` package id cannot self-update. The UI says
  so before wasting bandwidth. A signed stable release must be installed once;
  release-type development builds with the release application id can use that
  stable release line, subject to signature continuity.
- Exact signer comparison intentionally rejects cross-signature installs. If
  the release key is ever rotated, this updater will need an explicit signing
  lineage policy before it can accept the rotated key.
