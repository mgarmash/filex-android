# Requirements

High-level requirements for the MVP. IDs are stable: issues, tests and pull
requests refer to them. Detailed task decomposition belongs in the planning
issues, not here.

## Functional requirements

### FR-1 Server and authentication

- The user adds a filex server by URL and signs in with an API token.
- The token is validated against the server before it is saved.
- The token is stored in the Android Keystore; it is never written to logs,
  crash reports or backups.
- Signing out removes the token and local sync state for that account.
- TLS certificate failures are shown, never silently bypassed.

### FR-2 Browsing

- List the storages the account may open.
- Browse folders with names, sizes, modification times and thumbnails.
- Show file details and open/download a file.
- Pull to refresh; show offline/pinned state per item.
- Handle folders with thousands of entries without blocking the UI.

### FR-3 Transfers

- Download and upload with progress, cancel and retry.
- Uploads use the filex staged/resumable protocol and resume after process
  death.
- Transfers run in the background under WorkManager with network constraints.
- A queue is visible and survives restart.

### FR-4 Offline pins

- Pin a file or a folder; its content is downloaded and kept locally.
- Pinned content is browsable and openable without a network.
- Show pin status, local size and last sync time; allow unpin and cache eviction.
- Pins survive app restart and are restored after reinstall only through a new
  sync, never silently from stale state.

### FR-5 Two-way sync

- Sync applies only to pinned folders.
- The engine records a baseline of path, size and modification time, and asks
  the server `changes` per folder before walking it.
- Conflict rules follow `filex sync`:
  - a change on one side is copied to the other;
  - identical bytes settle without a copy;
  - differing edits keep both versions, with the server copy named beside the
    local one;
  - the first run never deletes;
  - a delete propagates only when the other side is unchanged;
  - an edit beats a delete.
- Sync is resumable and checkpoints settled transfers.
- Sync runs on a schedule and on demand, with Wi-Fi/charging options.
- Conflicts and failures are visible to the user; no silent overwrite.
- The engine is pure Kotlin and covered by unit tests on synthetic trees.

### FR-6 Share links

- Create a share link for a file or folder.
- Support the server's expiry, download limit and PIN options when available.
- Copy the link and send it through the Android share sheet.
- List the caller's links and revoke one.
- Open a link in the browser.

### FR-7 Push notifications

- Deliver filex events relevant to the account: a share received, a change in a
  pinned folder, a completed background transfer, and similar.
- Tapping a notification opens the item or the relevant screen.
- Per-category toggles; no notification storms (deduplicate and batch).
- Delivery works with the app backgrounded or killed, within the transport's
  documented limits.
- Core function must not require Google Play Services; the transport decision
  is recorded as an architecture decision.

### FR-8 Settings and diagnostics

- Server URL, account, sync schedule, network constraints and notification
  categories.
- Sync status per pinned folder: idle, syncing, error, last success.
- Export a diagnostic report that contains no token, password or file content.

## Non-functional requirements

### NFR-1 Platform

- Kotlin, Jetpack Compose, Gradle Kotlin DSL.
- `minSdk` 26 (Android 8.0) unless the planning agent finds a concrete blocker.
- Target and compile the current stable Android SDK at implementation time.
- JDK 17 toolchain.

### NFR-2 Architecture

- Offline-first: Room is the local source for the UI; the network fills it.
- WorkManager for deferrable background work; foreground service only for
  user-visible long transfers where the platform requires it.
- OkHttp for HTTP; kotlinx.serialization or Moshi for JSON (one choice, recorded).
- No RxJava, no legacy Fragment navigation.

### NFR-3 Security

- Tokens in Keystore-backed storage.
- No secrets in repository, logs, screenshots or diagnostics.
- TLS verification on; certificate pinning is optional and must not brick a
  self-hosted server after rotation.
- Server responses are validated; paths are never concatenated into shell or
  file URLs without encoding.

### NFR-4 Reliability

- File writes are atomic; a crash mid-write leaves the previous version intact.
- The database and sync journal survive process death.
- The sync engine is deterministic and unit-tested; fault injection covers
  interrupted upload, interrupted download and a killed process.
- A failed sync never deletes data.

### NFR-5 Performance

- The target library is about 20,000 files and 21 GB, with folders of several
  thousand entries.
- Streaming file IO; no whole-file buffering in memory.
- UI remains responsive during listing and sync.
- Thumbnails are cached and evicted separately from pinned content.

### NFR-6 Testing

- JVM unit tests for sync rules, path handling and conflict naming.
- Integration tests against a disposable filex instance or a test folder, never
  destructive operations on the production `f.mgr.sh`.
- Instrumented tests for database migrations and background workers where they
  catch real regressions.
- CI runs build, unit tests and lint on every pull request.

### NFR-7 Licensing and provenance

- MIT license for this repository.
- No code copied from Seadroid (AGPLv3) or other copyleft sources.
- Third-party dependencies must be license-compatible; the list is recorded.

### NFR-8 Localization and accessibility

- English and Russian at MVP; strings externalized.
- TalkBack labels for interactive controls; dynamic type; touch targets.

### NFR-9 API compatibility

- The filex OpenAPI document is vendored and pinned to a server version.
- The client reports the server version it is talking to.
- Unknown fields are ignored; missing optional fields degrade gracefully.

### NFR-10 Distribution

- Debug builds installable by sideload.
- Release builds signed; signing material never in the repository.
- Play Store publication is a later decision, not a blocker.

## Acceptance scenarios

| ID | Scenario | Expected |
| --- | --- | --- |
| A-1 | Pin an empty local folder against a populated server folder | Union merge; no deletes on first run; progress survives app kill |
| A-2 | Edit the same file offline on phone and on server | Both versions kept, server copy named beside local; no silent overwrite |
| A-3 | Delete a file on one side, leave the other untouched | Delete propagates after baseline |
| A-4 | Delete on one side, edit on the other | Edit wins; file returns |
| A-5 | Kill the app mid-upload | Next run resumes the staged upload, no duplicate final file |
| A-6 | Create, copy and revoke a share link | Link works and stops working after revocation |
| A-7 | Receive a notification with the app killed | Notification arrives within transport limits; tap deep-links correctly |
| A-8 | Invalid or revoked token | Clear error, no data loss, re-auth path |
| A-9 | Server offline during sync | Queue/backoff, UI shows offline, no deletes |
| A-10 | Storage folder renamed on server | Sync reports the missing path; no silent full re-upload |

## Open questions for the decomposition agent

All eight are resolved in [PLAN.md](PLAN.md#decisions-open-questions-of-requirementsmd)
and the ADRs under [adr/](adr/); kept here for reference.

1. Final application id, app name and repository package layout.
2. `minSdk` confirmation and target SDK.
3. Single account and single server in the MVP: confirm.
4. Push transport: UnifiedPush/ntfy via filex webhooks vs Web Push vs optional
   FCM. Record the decision and its limits.
5. Which filex server release is the compatibility baseline (the current
   deployment is `f.mgr.sh`; pin the exact release).
6. Whether sync is limited to subfolders of `personal` and `work`, or must
   support pinning a whole storage.
7. How much of the filex desktop UI vocabulary to copy (icons, conflict copy
   naming, status words).
8. Distribution target: sideload first, Play Store later.
