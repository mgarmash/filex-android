# Installing filex for Android

filex for Android is distributed as a signed APK on
[GitHub Releases](https://github.com/mgarmash/filex-android/releases). It is
not yet distributed through Google Play. The MVP requires Android 8.0 or newer
and is tested against filex server v0.62.1.

## 1. Download the APK

1. Open [github.com/mgarmash/filex-android/releases](https://github.com/mgarmash/filex-android/releases)
   in the phone browser (or on another computer and copy the files to the
   phone).
2. Download `filex-<version>.apk` and `filex-<version>.apk.sha256` from the
   release you want.
3. Do not install APKs mirrored or re-uploaded anywhere else.

## 2. Verify the SHA-256 checksum

Verify the APK before installing it. Put both downloaded files in the same
directory, then run one of the following:

- Linux: `sha256sum -c filex-<version>.apk.sha256`
- macOS: `shasum -a 256 -c filex-<version>.apk.sha256`
- Windows PowerShell: compare `(Get-FileHash .\filex-<version>.apk -Algorithm SHA256).Hash`
  with the first hexadecimal value in `filex-<version>.apk.sha256`.

The Linux/macOS command must print `filex-<version>.apk: OK`. If the checksum
does not match, delete the APK and download it again; do not install it.

## 3. Allow this installation

1. Tap the verified APK.
2. When Android blocks it, open the offered Settings screen and allow
   **Install unknown apps** for the app you used to open the APK, usually the
   browser or the Files app. On some Android versions the path is Settings →
   Apps → Special app access → Install unknown apps.
3. Return to the APK and tap **Install**.
4. Optionally revoke **Install unknown apps** from that browser/Files app after
   installation.

## 4. First run

1. Open **filex**.
2. Enter the server URL, including the scheme, for example
   `https://files.example.com`, and tap **Continue**. The app checks that the
   server is reachable and looks like filex.
3. Tap **Sign in with browser** and finish signing in there. The browser may
   return to the app automatically; if it displays a code instead, enter that
   code in the app. Alternatively choose **Use an API token**, paste a token
   created in the filex web UI and validate it.
4. After sign-in, browse a storage and folder. Open the details of the file or
   folder you want available offline and tap **Pin**.
5. Pinned items appear in the **Offline** tab. Keep the app open or leave it in
   the background while the first sync downloads the pinned content.
6. To use another server or user, open the account management screen and choose
   **Add account**. Each account keeps its own token, pins, mirrors, transfer
   queue, notification state and server location. Signing out one account
   deletes only that account's local data; other signed-in accounts are not
   removed.

## Private CA or self-signed certificates

filex for Android uses the system certificate store. It never offers to bypass
TLS validation.

If your server uses a certificate from a private CA:

1. Copy the CA certificate (not the server's private key) to the phone.
2. Open Android Settings → Security → Encryption & credentials → Install a
   certificate → CA certificate. The exact names vary by Android version.
3. Install the CA certificate and confirm Android's warning.
4. Return to filex and enter the server URL again.

If the certificate is self-signed rather than issued by a private CA, ask the
server administrator for the CA/certificate they expect clients to trust. Do
not disable TLS verification or use HTTP except for a local test server on
`localhost`, `127.0.0.1` or the emulator host `10.0.2.2` in debug builds.

## Notification delivery limits

Polling works on every server and needs no push service:

- while filex is open, the server bell is checked about every 30 seconds;
- in the background, Android cannot run the polling worker more often than
  about every 15 minutes and may delay it longer;
- battery saver, Doze and manufacturer battery managers can delay polling
  further;
- a force-stopped app delivers nothing until it is opened again.

On Android 13 and newer, allow the notification permission when prompted, or
enable it later from Android's app settings. Per-category notification switches
are under More → Settings → Notifications.

## Instant notifications with ntfy

For notifications within seconds without Google services:

1. Install a UnifiedPush distributor on the phone, for example **ntfy** from
   F-Droid.
2. Ask the server operator to allow the distributor's push host. For the public
   ntfy service the filex server needs `FILEX_PUSH_HOSTS=ntfy.sh`; for a
   self-hosted ntfy server it needs that server's host instead. Then restart or
   redeploy filex.
3. In filex open More → Settings → Notifications and turn on **Instant
   notifications**.
4. Choose the distributor if Android asks, then enter the account password (and
   the one-time code if the account requires it). The password is used once to
   create the session needed for push device registration and is not stored.

The status line shows the distributor and registration date when setup
succeeds. If the server refuses the endpoint, it names the host that must be
added to `FILEX_PUSH_HOSTS`.

Turning the switch off unregisters the phone from the distributor. Because no
sign-in session is kept, the server-side push device remains listed until it is
removed in the filex web UI; filex also forgets endpoints that stop accepting
pushes.

## Battery optimisation

Android may stop or delay background sync and polling to save battery. For the
most reliable sync:

1. Open Android Settings → Apps → filex → Battery (the exact path varies).
2. Choose **Unrestricted** or **Allow background activity**.
3. If the phone manufacturer adds another battery manager (common on Xiaomi,
   Oppo, Vivo, Huawei, Honor and Samsung devices), exempt filex there too.

This does not make sync continuous: transfers and sync still run through
WorkManager and can wait for the network, charging state and system maintenance
windows configured in the app.

## Updating

A signed stable installation can update itself: open **Settings → App updates**
and check for updates. The updater uses only stable GitHub releases, downloads
over an unmetered connection by default, verifies the published SHA-256 and
requires the APK package id and signing certificate to match the installed app
before offering installation. Android's system installer still asks for final
confirmation, and Android may first require the per-app "install unknown apps"
permission.

CI/debug development builds are not release-channel builds. In particular a
debug build with the `.debug` application-id suffix cannot be updated in place;
install one signed stable APK first. Manual sideloading remains available:
download `filex-<version>.apk` and `.sha256` from GitHub Releases, verify the
checksum as above, and install the APK over the existing app.

Android installs the update only when it is signed by the same release key and
the version is not a downgrade. Account data, settings, pins and the sync
baseline are preserved. Check the release notes before updating for any
additional migration steps.

When upgrading from v0.1.x to the multi-account release, the first launch
migrates the existing server account to the preserved legacy account id,
re-keys its token, moves `pins/<storage>` mirrors under that account and
requeues unfinished legacy WorkManager jobs. The migration is designed to be
restartable: if the phone or app stops during it, open filex again and let it
finish. A migration failure must be reported in the app rather than corrected
by deleting server data; do not uninstall before copying the exact error.

Releases with per-account DocumentsProvider roots can require re-granting
Android Files app tree access that was granted to the old single "pins" root;
existing pinned files remain on the device and are shown again after the new
account root is granted. UnifiedPush registrations are also migrated to the
legacy account's connector instance; accounts added later use separate
instances, so disabling or signing out one account does not unregister push
for another account.

## Uninstalling cleanly

1. Preferably open filex first and use **Sign out**. This deletes offline
   copies, the transfer queue and settings from the device.
2. In the filex web UI, revoke the API token and remove any remaining push
   device for the phone.
3. Uninstall filex from Android.

Uninstalling without signing out also removes the app's private local data,
but it cannot revoke server-side tokens, shares or push-device registrations.
