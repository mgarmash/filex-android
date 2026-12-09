# ADR-0009: Favorites separated from offline synchronization

Status: accepted (2026-12-09). Covers issue #70. Amends the product meaning of
"pin" in ADR-0003 without changing the sync-engine rules of ADR-0004 or the
account isolation of ADR-0008.

## Context

The v0.1/v0.2 product used one action, "make available offline", for two
different user intents: remembering a file or folder, and keeping a continuously
synchronized local working copy. The owner feedback in issue #70 requires a
lighter favorite/bookmark that costs no network or disk work, with offline
synchronization as an explicit per-favorite option.

The existing pin implementation is correct and is deliberately reused: it owns
the mirror layout, first-run/incremental sync state, baselines, issue ledger,
DocumentsProvider exposure, absorption and local-change safety rules.

## Decision

### One row, two product states

A favorite is represented by the existing account-scoped `pins` row with an
`offline_enabled` boolean. The table and column names remain `pins`/`PinRow`
internally to avoid rewriting correct sync machinery, but the user-visible
product term is **favorite**.

- `offline_enabled = 0`: a lightweight bookmark. It has no mirror requirement,
  no baseline or sync issue ownership, no sync worker fan-out, no
  DocumentsProvider presence, no offline availability badge and no freshness
  badge. It only records the account, remote path, kind and creation time and
  remains navigable online.
- `offline_enabled = 1`: exactly the old pin. Every ADR-0003 mirror and
  ADR-0004 sync invariant applies unchanged.

Only offline-enabled rows participate in coverage, absorption, availability,
sync scheduling, mirror reads and writable SAF exposure. A plain favorite may
therefore exist below an offline-enabled parent. It cannot become a duplicate
sync root; the UI presents that state as inherited offline coverage rather than
creating nested mirrors.

### Transitions

- Starring inserts a plain favorite and performs no download or mirror write.
- Enabling offline sync keeps the same favorite row/id, marks it queued,
  creates the mirror root if needed and schedules the normal sync path. When a
  directory is enabled, existing offline-enabled children are absorbed using
  the ADR-0003 baseline re-keying rule. The absorbed rows are not deleted;
  they are demoted to plain favorites so the user's bookmarks survive while
  there is only one sync root.
- Disabling offline sync keeps the favorite but first runs the existing dry-run
  local-change decision. After the user discards or synchronizes those changes,
  the mirror, baseline rows and issue rows are removed and all sync ownership
  fields are reset.
- Removing a plain favorite deletes only its row. Removing an offline-enabled
  favorite uses the same safe decision and mirror-removal flow as disabling
  offline sync, then deletes the row.

### Migration

Room schema v4 adds `offline_enabled INTEGER NOT NULL DEFAULT 1` to `pins`.
Every pre-upgrade row therefore becomes an offline-enabled favorite. The DDL is
guarded by `PRAGMA table_info`, so invoking the migration edge again is a no-op;
inside one upgrade the statement is transactional SQLite DDL and cannot leave a
half-migrated database. No mirror, baseline, cursor or ledger bytes move because
ADR-0008 already made mirrors account-scoped, so there is no filesystem phase
needing the v2→v3-style filesystem journal. Crash safety comes from the atomic
schema migration itself; the migration test invokes the edge twice and verifies
that rows, sync metadata and baselines survive with offline sync enabled.

## Consequences

- The bottom navigation item is **Favorites**. The aggregate list is grouped or
  labelled by account and exposes the offline-sync toggle for each row.
- Freshness and sync-status presentation is restricted to rows that are
  offline-enabled themselves. Plain favorites show bookmark/navigation state
  only. A plain favorite covered by an offline parent is shown as covered by
  that parent rather than as an independently syncable root.
- Existing mirrors, baselines, cursors, held-change state and local bytes are
  preserved across upgrade; the first post-upgrade sync is incremental.
- The sync engine contract does not know about favorites. App/data boundaries
  filter out plain rows before constructing sync work or provider roots.
