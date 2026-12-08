# Installing filex for Android

The release installation guide is completed in T-18. This section is already
linked from the sign-in flow because it is needed for self-hosted servers.


## Instant notifications

Polling works on every server and needs no push service. For notifications within seconds without Google services:

1. Install a UnifiedPush distributor on the phone, for example **ntfy** from F-Droid.
2. Ask the server operator to allow the distributor's push host. For the public ntfy service the filex server needs `FILEX_PUSH_HOSTS=ntfy.sh`; for a self-hosted ntfy server it needs that server's host instead. Then restart/redeploy filex.
3. In filex open More → Settings → Notifications and turn on **Instant notifications**.
4. Choose the distributor if Android asks, then enter the account password (and the one-time code if the account requires it). The password is used once to create the session needed for push device registration and is not stored.

The status line shows the distributor and registration date when setup succeeds. If the server refuses the endpoint, it names the host that must be added to `FILEX_PUSH_HOSTS`.

Turning the switch off unregisters the phone from the distributor. Because no sign-in session is kept, the server-side push device remains listed until it is removed in the filex web UI; filex also forgets endpoints that stop accepting pushes.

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
