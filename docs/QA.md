# Device QA checklist

This is the manual release-candidate pass. Run it on at least one real Android
device with the signed release APK. Use a disposable filex v0.62.1 server or a
test account/server only: several checks delete or overwrite test data. Never
run the write or destructive checks against the production `f.mgr.sh` server.

Record every row in **Verified on / build** as `date, device/Android version,
filex versionName/versionCode` (for example `2026-12-08, Pixel 7/Android 15,
0.1.0/100`). Leave the column blank until the row passes.

## Test fixture

Before starting:

1. Install the release candidate as described in `docs/INSTALL.md` and confirm
   the version in More/About or Android's app information screen.
2. Sign in to a test filex v0.62.1 account that can write to a test storage.
3. Prepare a server folder `qa-sync` containing nested folders, small text
   files and one file larger than 8 MiB (large enough to use staged upload).
4. Prepare a second test folder `qa-share` for share-link checks.
5. Have `adb` connected and the filex web UI open for server-side changes.
6. Unless a row says otherwise, start with the device online, battery above
   50%, battery saver off and at least 2 GiB free.

## Checklist

| # | Check | Steps | Expected result | Verified on / build |
| --- | --- | --- | --- | --- |
| 1 | **A-1 first pin union merge and kill recovery** | Create a new empty pin by pinning populated `qa-sync`. While the first sync is visibly transferring files, put the app in the background and run `adb shell am kill io.github.mgarmash.filex`. Reopen filex and let sync finish. | The first run copies server content down and never deletes server data. Progress or state survives the kill, sync resumes or restarts safely, and the final local mirror matches the server union with no duplicates. | |
| 2 | **A-2 edit same file on both sides** | After a successful baseline sync, take the phone offline or pause sync. Edit the same pinned text file locally through the app's document access and differently in the web UI/server. Re-enable network and run sync now. | Both versions are kept. The server copy is named beside the local copy using the filex conflict-copy naming, no edit is silently overwritten, and the conflict is visible in pin details/notifications. | |
| 3 | **A-3 delete on one side only** | After a clean sync, delete one synced file only in the web UI. Run sync. Repeat the inverse case by deleting a different file only on the device and running sync. | Each deletion propagates to the unchanged other side after the baseline. No unrelated file is deleted. | |
| 4 | **A-4 delete versus edit** | After a clean sync, delete a file in the web UI while editing the same file locally (or the inverse). Run sync. | The edit wins: the edited file is restored or uploaded to the side where it was deleted. Neither version is lost. | |
| 5 | **A-5 kill during staged upload** | Add or edit a file larger than 8 MiB locally. Start the upload/sync, wait until part of it has transferred, put the app in the background and run `adb shell am kill io.github.mgarmash.filex`. Reopen and let the transfer/sync finish. | The next run resumes the staged upload from the server-reported offset or safely restarts without corrupt bytes. Exactly one final server file exists; there is no duplicate final file. | |
| 6 | **A-6 share link lifecycle** | Open a file in `qa-share`, create a share link with a short expiry or download limit, copy it, open it in the browser, then revoke it in filex and open it again. | The copied URL works while active. Revocation is reflected immediately or after the server round trip, and the browser no longer downloads through the revoked link. | |
| 7 | **A-7 notification while backgrounded/killed and deep link** | Enable notifications. Put filex in the background and run `adb shell am kill io.github.mgarmash.filex` (do not force-stop it). Trigger a server event for the account, wait within the active transport's documented limit, then tap the notification. Repeat with instant notifications if ntfy is configured. | Polling delivery is bounded by Android's background WorkManager schedule rather than a real-time guarantee; instant delivery should arrive within seconds. The tap opens the relevant notification target or a useful fallback screen, not a blank screen. | |
| 8 | **A-8 invalid or revoked token** | Revoke the app's API token in the filex web UI. Return to filex and pull to refresh or wait for sync/polling. Then sign in again with a valid token/browser flow. | The app shows a clear re-authentication error. It does not delete pins, baselines, queued transfers or local files merely because the token is invalid. Re-auth succeeds and normal operation resumes. | |
| 9 | **A-9 server offline during sync** | Start with pending local and server changes. Stop the disposable server or disconnect its network, then run sync and pull to refresh. Restore the server and retry. | The app reports offline/server failure with backoff or retry state. The failed pass makes no deletes and does not corrupt the baseline. After recovery the pending changes converge correctly. | |
| 10 | **A-10 pinned folder renamed on server** | After a clean sync, rename or move the pinned remote folder in the web UI. Run sync. | The pin reports the remote path as missing. The local mirror is not deleted and the app does not silently re-upload the whole tree as a new folder. | |
| 11 | **Process death during ordinary browsing and queueing** | Browse several folders, enqueue a download/upload, put the app in the background, run `adb shell am kill io.github.mgarmash.filex`, reopen it and rotate through Files, Offline, Transfers and More. | No crash or blank state. Cached folders render, the transfer queue is still present, and workers resume according to their network constraints. | |
| 12 | **Doze** | With sync/notification work pending, run `adb shell dumpsys battery unplug` and `adb shell dumpsys deviceidle force-idle`. Wait at least two minutes, then run `adb shell dumpsys deviceidle unforce` and `adb shell dumpsys battery reset`. | During forced idle Android may defer work and no battery-heavy activity occurs. After idle is exited, pending sync/notification work resumes without duplicates or lost queue rows. | |
| 13 | **Airplane mode** | Enable airplane mode. Browse previously loaded folders and pinned content, try a refresh and a sync, then disable airplane mode. | Pinned/cached content remains browsable and openable. Errors are explicit offline states rather than crashes or endless spinners. Network recovery refreshes data and syncs pending changes. | |
| 14 | **Low storage** | On a sacrificial test device or emulator, fill free space to under about 500 MiB, then download or sync a file larger than the remaining space. Free space and retry. | The transfer/sync fails with a visible storage error. A partial file is not presented as complete, no unrelated local or remote data is deleted, and the retry completes cleanly after space is freed. | |
| 15 | **Sign-out wipe** | Create pins, cached browsing data, queued transfers and non-default settings. Use More/Account → Sign out and confirm. Inspect the UI, then sign in again. | The confirmation accurately warns about local deletion. Afterward the token, offline copies, transfer queue and settings are gone from the device and the app returns to onboarding. Server files remain intact. | |
| 16 | **Rotation** | Rotate the phone between portrait and landscape on onboarding, folder browsing, file details, transfers, shares and notification settings; rotate during a visible transfer if possible. | No crash, duplicated dialog, lost form input or reset transfer state. Layouts remain usable in both orientations. | |
| 17 | **Dark mode and sign-in contrast** | Sign out or install fresh. With Android system dark mode off, inspect every onboarding state: server URL entry, server check progress, sign-in choices, expanded API-token field and validation progress, browser hand-off, manual-code field and entry progress. Repeat the same pass with Android system dark mode on; if filex has a theme setting, exercise each theme choice in both system modes. | Screens follow the selected/system theme without unreadable contrast, missing icons or stale surfaces. Server URL/token/manual-code text and labels, all buttons, errors and progress indicators are clearly readable in light and dark themes, and the browser sign-in page is legible before returning to the app. | |
| 18 | **Russian locale** | Set the device language to Russian, restart filex, inspect onboarding, browsing, transfers, share creation, notifications and settings. Then switch back to English. | User-visible strings are Russian where translations exist, plurals and formatted values are correct, and no untranslated English text appears in core flows except proper nouns/server content. English still works after switching back. | |
| 19 | **TalkBack spot check** | Enable TalkBack. Navigate onboarding/sign-in, a folder list, file details, pin/share actions, transfers and notification settings using swipe order and activate representative controls. | Interactive controls have meaningful labels or content descriptions, focus order is understandable, state changes/errors are announced, and no core action is unreachable. Disable TalkBack after the check. | |
| 20 | **Install/update smoke** | Install the release APK, open it once, then install the same APK or a later test build signed with the same key over it. Also try a differently signed build only on a disposable device/emulator. | The same-signature update installs without wiping data. Android refuses a signature mismatch or downgrade rather than installing a broken hybrid. | |

## Completion rule

A release candidate may ship only when rows 1–20 are filled in for the same
build, or the release manager explicitly accepts a documented exception. Any
failure must include the exact build, device, Android version, server version,
steps and a linked issue.
