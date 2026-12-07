# T-13 Notifications: bell polling, Android notifications, deep links

Epic: #5. Requirements: FR-7, FR-8 (categories). Scenario: A-7 (polling
transport). Depends on: T-05, T-08; uses the `Notifier` from T-11 (create it
here if T-11 has not landed; coordinate through the interface in
`:app/.notify`).

## Goal

The pipeline of ADR-0005 option A: server bell rows and local events become
Android notifications with correct categories, deduplication, batching and
deep links, also when the app is backgrounded or killed.

## Scope

- `NotificationRepository` (`:core:data`): `poll()` = `notifications(unread=true,
  limit=50)` → rows with `id > lastSeenId` and not in `shown_notifications`
  → category by `event` (table in ADR-0005; unknown events → Server) →
  drop disabled categories and the "My file activity" category unless
  enabled → returns the list to show and advances `lastSeenId` (never
  backwards). At sign-in set `lastSeenId` to the newest id (one call with
  `limit=1`) so history is not replayed. `observeBell()` for the screen
  (`notifications(unread=false, limit=50)` pages), `markRead(id)`,
  `markAllRead()`.
- `Notifier` (`:app/.notify`): channels per ADR-0005 / ARCHITECTURE.md
  (created at app start, names localized); posts one notification per row
  (title = row title, text = row body, `setWhen(created_at)`, group per
  category, tag `filex-<id>` so a row is never shown twice); more than 3 new
  rows in one poll → one summary "5 new notifications" per category with an
  `InboxStyle` of the first lines; tap → `PendingIntent` to `MainActivity`
  with deep-link extras (`notif_id`, target kind/storage/path/share).
- Deep-link router (`:app/.nav`): ADR-0005 "Tap" rules; marks the row read in
  the background.
- `NotificationPollWorker`: periodic 15 min, network CONNECTED,
  `KEEP`; plus `notif-now` one-time expedited (used by push in T-14 and by
  app start). While the app is in the foreground (`ProcessLifecycleOwner`
  STARTED), poll every 30 s with a coroutine instead.
- Local events through `Notifier`: transfer finished/failed (channel
  `transfers`, only for user-started transfers, one per transfer, finished
  ones auto-cancel after tap), sync conflicts/errors (from T-11).
- Notifications screen (More → Notifications): list with unread dot, time,
  title/body, tap = deep link, "Mark all read"; badge with
  `unreadCount` on the More tab.
- Settings → Notifications: one toggle per category (ADR-0005 defaults), a
  link to Android channel settings, `POST_NOTIFICATIONS` permission state
  with a "Allow" button on 33+. Text explaining delivery limits (polling up to
  15 min, delayed by battery saver).

## Tests

- Repository: categorisation table, disabled category dropped, dedupe across
  two polls, `lastSeenId` monotonic, initial baseline, unknown event → Server.
- Router: each target kind → expected route/intent (`share` → browser URL
  `<server>/s/<id>`).
- Worker with `work-testing`: posts expected notifications (Robolectric
  `ShadowNotificationManager`), summary when > 3.

## Acceptance

- A-7 (polling): on the test server make the admin create a file request
  (drop) link and upload through it with curl while the app is killed
  (swipe away): within 15 min (or immediately after `adb shell cmd jobscheduler run`
  on the work job) the notification appears; tap opens the drop folder.
- CI green.
