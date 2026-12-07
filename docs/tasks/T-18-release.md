# T-18 Release pipeline, install guide and QA checklist

Epic: #6. Requirements: NFR-10, NFR-6, NFR-7. Depends on: T-01 (pipeline
part can land early); the docs are finished last.

## Scope

- `.github/workflows/release.yml` on tags `v*` (ADR-0007): JDK 17, decode
  `FILEX_KEYSTORE_BASE64` to `$RUNNER_TEMP/release.jks`, export the four
  `FILEX_*` env vars from secrets, `./gradlew -PfilexVersion=${TAG#v}
  :app:assembleRelease`, `apksigner verify --print-certs`, rename to
  `filex-<version>.apk`, compute SHA-256, create the GitHub Release with
  `gh release create` (notes from `CHANGELOG.md` section of that version),
  attach APK + `.sha256`. Fails if signing secrets are missing (no unsigned
  release). No secret is echoed (`set +x`, masked).
- R8: verify the release APK runs (keep rules for kotlinx.serialization
  `@Serializable` classes and companion serializers, OkHttp/Okio
  platform warnings, Room generated code, WorkManager workers by class name,
  Coil). A release-build smoke test in CI: `assembleRelease` with a throwaway
  keystore generated in the job (`keytool`) so minification problems fail PRs
  (`ci.yml` job `release-smoke`, runs on `main` pushes only to save minutes).
- `CHANGELOG.md` (Keep a Changelog format) with `0.1.0` notes.
- `docs/INSTALL.md`: download the APK from Releases, verify SHA-256, allow
  "Install unknown apps" for the browser/Files app, first run (server URL,
  browser sign-in, pin a folder), private CA trust path (install the CA under
  Settings → Security → Encryption & credentials → Install a certificate →
  CA certificate), delivery limits for notifications, instant notifications
  with ntfy (from T-14), battery optimisation note (allow background
  activity for reliable sync), how to update, how to uninstall cleanly.
- `docs/QA.md`: the device test pass — a numbered checklist covering
  A-1…A-10, process death (`adb shell am kill`), Doze
  (`adb shell dumpsys deviceidle force-idle`), airplane mode, low storage,
  sign-out wipe, rotation, dark mode, Russian locale, TalkBack spot check;
  each item with steps, expected result and a "verified on / build" column.

## Acceptance

- A tag on a fork/branch dry run (`workflow_dispatch` with a test keystore
  secret) produces a signed APK; `apksigner verify` passes. CI green.
