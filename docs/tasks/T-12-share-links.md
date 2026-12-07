# T-12 Share links

Epic: #4. Requirements: FR-6. Scenario: A-6. Depends on: T-05, T-08.
Parallel with T-09/T-10/T-11.

## Goal

Create, copy, send, list, open and revoke filex share links from the phone.

## Scope

- `ShareRepository` (`:core:data`): `create(path, options)`,
  `refreshMine()` (pages of 50 into `shares_cache`), `observeMine()`,
  `revoke(id)`.
- Create dialog (details sheet → "Share link"): options shown only when the
  server supports them (epic #4): expiry (none / 1 day / 7 days / custom date,
  max = `ServerInfo.shareMaxTtlDays` when set; when the server answers
  `expiry_clamped: true` show "The server shortened the expiry to <date>"),
  max downloads (empty = unlimited, 1..9999), "Protect with a PIN" toggle.
  Create → result sheet: URL, PIN (if generated: shown **once** with a
  warning "Save it now — it is not shown again"; included in the share text
  only if the user ticks "Include PIN"), buttons Copy (ClipboardManager with
  `ClipDescription.EXTRA_IS_SENSITIVE` for the PIN), Share (`ACTION_SEND`
  text chooser), Open in browser.
- More → Shares screen: my links (active by default, toggle "Show expired"),
  row: item name + storage path, created, expiry, downloads `count/max`,
  PIN badge, state; actions Copy, Share, Open, Revoke (confirm). Pull to refresh.
- A link to a pinned or online item looks the same (no offline dependency).
- Errors: 403 (no `share.links` permission) → "You are not allowed to create
  links on this server".

## Tests

- `ShareRepository` with MockWebServer + Room: create mapping incl. PIN and
  clamped expiry, list paging, revoke removes from cache.
- Compose test of the create dialog hiding expiry options above the server max.

## Acceptance

- A-6 against the local test server: create with PIN and limit, copy, open
  the URL in a browser (works), revoke, the URL answers 410 (verified with
  curl). CI green.
