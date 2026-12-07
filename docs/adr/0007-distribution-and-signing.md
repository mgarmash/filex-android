# ADR-0007: Builds, signing and distribution

Status: accepted (2026-12-07). Covers NFR-10, epic #6.

## Decision

- **Debug** builds: signed with the default debug key, `applicationIdSuffix
  ".debug"`, produced by CI on every PR as an artifact
  (`app-debug.apk`).
- **Release** builds: R8 minify + resource shrinking on; signed with a
  release key that never enters the repository. Gradle reads the signing
  config from environment variables, and skips signing (unsigned APK) when they
  are absent:
  `FILEX_KEYSTORE_FILE`, `FILEX_KEYSTORE_PASSWORD`, `FILEX_KEY_ALIAS`,
  `FILEX_KEY_PASSWORD`.
- CI release: pushing a tag `v*` runs `release.yml`: decode the keystore from
  the secret `FILEX_KEYSTORE_BASE64` to a temp file, build
  `assembleRelease`, verify with `apksigner verify`, attach
  `filex-<version>.apk` and its SHA-256 to a GitHub Release.
- `versionName` = the tag without `v` (`0.1.0`); `versionCode` =
  `major*10000 + minor*100 + patch`. Local builds default to `0.0.0-dev`/1.
- The release keystore is generated once by the repository owner (or the lead
  agent on the owner's machine), stored outside the repo with a backup, and
  uploaded as GitHub secrets. Losing it means users must uninstall to update.
- Distribution: GitHub Releases, sideload. Play Store later.
- CI never prints secrets and never publishes Gradle build scans.
