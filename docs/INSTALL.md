# Installing filex for Android

The release installation guide is completed in T-18. This section is already
linked from the sign-in flow because it is needed for self-hosted servers.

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
