# T-07 App shell, onboarding, sign-in and sign-out

Epic: #1. Requirements: FR-1, FR-8 (account), NFR-3, NFR-8. Scenario: A-8.
Depends on: T-02, T-04. Parallel with T-05, T-06.

## Goal

A person installs the app, enters a server URL, signs in through the browser
(or pastes a token), lands on an empty Files screen, and can sign out.

## Scope

- `AppContainer` (manual DI): OkHttpClient, `FilexClient` factory bound to
  `TokenStore`, `FilexDatabase`, `SettingsStore`, `AccountRepository`.
  `AccountRepository.authState: StateFlow<AuthState>` =
  `SignedOut | SignedIn(account, serverInfo) | Reauthenticate(account)`.
  A shared OkHttp `Interceptor` flips `Reauthenticate` on any 401.
- Navigation with type-safe routes (docs/ARCHITECTURE.md), Material 3
  scaffold, bottom bar Files · Offline · Transfers · More (the last three show
  "Coming soon" placeholders for now — replaced by later tasks).
- Onboarding flow (`ui.onboarding`):
  1. **Server**: URL field (keyboard `Uri`, autofill off), "Continue" →
     `health()` + `capabilities()`; show server version; errors: DNS/connect
     ("Cannot reach …"), TLS (`SSLHandshakeException` → "Certificate not
     trusted: <issuer>" + link to INSTALL.md section), not filex (no
     `/healthz` JSON) — never offer to bypass TLS. Release < v0.62.0 → warning
     card, allowed to continue.
  2. **Sign in**: primary button "Sign in with browser" → `PkceAttempt` saved to
     `SettingsStore.pendingAuth` → Custom Tab to `loginUrl`. Secondary "Use an
     API token" → paste field (masked, with show toggle).
  3. `AuthCallbackActivity` handles `filex://auth?state&code`: match
     `pendingAuth.state` (mismatch → ignore with a toast "Sign-in link
     expired"), `exchangeDesktopCode`, then validate. The waiting screen
     (shown while the browser is open and after returning) has "Enter code
     manually" for the code shown by the web page. Pending attempts older
     than 10 min are discarded.
  4. Validate token: `me()`; on success save token (`TokenStore`), account,
     serverInfo, `onboardingDone=true`, go to Files. On 401 "Token rejected".
- Re-auth (A-8): when `Reauthenticate`, a non-dismissable banner on every
  screen "Signed out by the server — sign in again" → the sign-in step with
  the stored URL; a token for a different `user.id` is refused ("Sign out
  first"). Pins/transfers are kept.
- Sign-out (More → Account → Sign out): confirmation dialog listing what is
  deleted (offline copies, queue, settings) and that the server token remains
  valid until revoked in the web UI (button opens `<server>/drive/`). Then
  cancel all WorkManager work, `wipeAll`, restart to onboarding.
- Strings EN + RU for everything added. Content descriptions on icon buttons.

## Tests

- Robolectric/JVM: `AccountRepository` state machine with a MockWebServer:
  URL normalisation errors, capabilities parse, exchange success, state
  mismatch ignored, expired attempt, 401 → Reauthenticate, different-user
  re-auth refused, sign-out wipes (DB empty, token null).
- Compose UI test (Robolectric) for the server step validation message.

## Acceptance

- Manual on device/emulator against the local test server
  (`scripts/filex-test-server.sh` from T-19, or a hand-started container):
  browser sign-in completes and returns to the app; token paste works;
  revoking the token in the web UI then pulling to refresh shows the re-auth
  banner (A-8). Record what was verified in the PR.
- `scripts/gradlew-locked :app:testDebugUnitTest :app:lintDebug assembleDebug` green; CI green.

## Out of scope

Browsing content (T-08), push registration (T-14).
