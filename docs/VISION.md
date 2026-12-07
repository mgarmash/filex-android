# Vision

## Problem

filex has a web app (installable as a PWA), a desktop app and a CLI, but no
native Android client. A PWA covers browsing, uploads and sharing, yet it
cannot do what a phone client must do reliably:

- keep selected folders available offline and in sync in the background;
- survive process death, Doze and network changes during a large transfer;
- receive notifications when the browser is closed;
- integrate with the Android share sheet and file providers.

The previous Android client depended on a Seafile server that is no longer
running. There is nothing to migrate; this is a new client.

## Users

Primary: the owner of a small self-hosted filex instance (the first deployment
is `f.mgr.sh`), using one account on one phone.

Secondary: any filex operator who wants a native Android client instead of the
PWA.

## Product principles

1. **The server is the source of truth.** The phone keeps a working copy, not a
   second authority.
2. **Never lose data.** A conflict keeps both versions; a delete propagates only
   after both sides are known. The desktop sync rules are the reference.
3. **Offline means usable, not cached.** A pinned folder can be browsed, opened
   and edited without a network; changes are queued and replayed.
4. **Least privilege.** Use a filex API token scoped to the needed folders where
   possible, stored in the Android Keystore.
5. **No Google dependency for core function.** Sign-in, sync and file access
   must work without Google Play Services. Push transport is chosen with this
   constraint in mind.
6. **Boring, testable technology.** Kotlin, Compose, Room, WorkManager, OkHttp.
   The sync engine is pure Kotlin and testable on the JVM.
7. **One server per account in the MVP.** Multi-account and multi-server are
   later work.

## Scope

### In the MVP

- Server setup and token authentication.
- Storage and folder browsing.
- Download, open, upload and resumable transfers.
- Offline pins for selected files and folders.
- Two-way sync for pinned folders, using the filex desktop conflict rules.
- Share-link creation, copying and revocation.
- Push notifications for relevant filex events, with deep links.
- Background work that respects Android battery and network constraints.
- English and Russian UI.

### Out of the MVP

- Camera upload and folder backup.
- End-to-end encrypted folders (filex E2E).
- Document editing, Office integration, wiki/sdoc.
- Multi-account, multi-server, tenant switching.
- iOS, web, desktop.
- Play Store release is desirable but not required for the first usable build.

## Success criteria

The MVP is successful when, against a real filex server:

1. A pinned folder with thousands of files and tens of gigabytes survives a
   first sync, an app kill and a network loss, and resumes without duplicating
   or losing files.
2. An edit made offline on the phone and an edit made on the server merge
   according to the desktop rules: both versions are kept when they differ,
   and identical bytes settle without a copy.
3. An offline delete made on one side propagates only after the baseline
   exists, and an edit beats a delete.
4. A share link can be created, copied through the Android share sheet and
   revoked from the phone.
5. A relevant filex event reaches the phone with the app backgrounded or
   killed, and tapping it opens the right item.
6. No requirement in `REQUIREMENTS.md` is silently dropped; deviations are
   recorded as decisions.

## Constraints

- filex API only; no private server modifications in the MVP.
- filex `changes` answers a boolean per folder, not a list of changed paths, so
  sync walks changed folders.
- The filex OpenAPI document covers the files API; authentication endpoints are
  outside it and must be verified against the server.
- filex has Web Push for browsers, not an FCM integration. The Android push
  transport is an open design decision.
- Seadroid is AGPLv3 and must not be used as a code base for this MIT project.
