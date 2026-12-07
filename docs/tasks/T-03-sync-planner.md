# T-03 Sync planner (pure port of filex plan.go + hold rule)

Epic: #3. Requirements: FR-5, NFR-4, NFR-6. Scenarios: A-1..A-4 (planning
half). Depends on: T-01 (and `:core:model` from T-02 is NOT needed: the
planner works on rel strings). Parallel with T-02, T-04.

## Goal

`io.github.mgarmash.filex.sync.plan` in `:core:sync`: the pure decision
function of ADR-0004, byte-for-byte compatible with the filex desktop engine.

## Reference

filex tag v0.62.1 (same commit f.mgr.sh runs). A clone is at
`/tmp/filex-v0.62.1`; if missing:
`git clone --depth 1 --branch v0.62.1 https://github.com/BRF-Tech/filex /tmp/filex-v0.62.1`.
Port `backend/internal/filesync/plan.go`, the `shouldHold`/`holdLocalOnly`
parts of `hold.go`, and the cases of `plan_test.go`. filex is MIT: put
`// Ported from BRF-Tech/filex v0.62.1 backend/internal/filesync/plan.go (MIT).`
at the top of each ported file.

## Scope

- Types exactly as ADR-0004 "Data model": `Node`, `Snapshot`,
  `BaselineEntry`, `Baseline`, `ActionKind`, `Action`, `PlanOptions`.
- `object Planner { fun plan(local, remote, base, opts): List<Action> }`
  implementing the rules table, the plan-time signatures and the final stable
  sort, with the same `reason` strings as Go.
- `fun nearlySameFile(l: Node, r: Node): Boolean` (±2000 ms, equal size, both files).
- `fun conflictName(rel: String, now: ZonedDateTime?): String` with the marker
  regex from ADR-0004 and Go `path.Ext` semantics.
- `fun nextBaseline(local, remote): Baseline` (port, used by tests).
- `object Hold { fun shouldHold(actions, remote, firstRun, holding, filePin): Pair<Boolean, Boolean>; fun holdLocalOnly(actions, base): HoldResult }`
  — `MASS_UPLOAD_THRESHOLD = 100`; held items map rel → local signature.

## Tests (JUnit, `:core:sync:test`)

1. Port every test in `plan_test.go` (14 tests at v0.62.1).
2. One test per row of the ADR-0004 rules table (name the test after the row).
3. `conflictName` fixtures with `now = 2026-08-07T14:05 (Europe/Berlin)`:

   | input rel | expected |
   | --- | --- |
   | `report.xlsx` | `report (server copy 2026-08-07 14-05).xlsx` |
   | `dir/sub/report.xlsx` | `report (server copy 2026-08-07 14-05).xlsx` (base name only) |
   | `README` | `README (server copy 2026-08-07 14-05)` |
   | `.bashrc` | ` (server copy 2026-08-07 14-05).bashrc` (leading space, Go behaviour) |
   | `archive.tar.gz` | `archive.tar (server copy 2026-08-07 14-05).gz` |
   | `report (server copy 2026-08-01 09-00).xlsx` | `report (server copy 2026-08-07 14-05).xlsx` |
   | `report (server copy 2026-08-01 09-00) (2).xlsx` | `report (server copy 2026-08-07 14-05).xlsx` |
   | `x (server copy 2026-01-01 00-00) (local copy 2026-01-02 00-00).txt` | `x (server copy 2026-08-07 14-05).txt` |
   | `(server copy 2026-01-01 00-00).txt` | `(server copy 2026-01-01 00-00) (server copy 2026-08-07 14-05).txt` |
   | `report.xlsx`, `now = null` | `report (server copy).xlsx` |
4. Hold: 101 local-only uploads + remote with one file on first run → hold;
   100 → no hold; 101 into an empty remote (dirs only) → no hold; not first run → no hold;
   already holding → hold regardless.
5. Determinism: the same inputs given as `HashMap`s built in different
   insertion orders produce identical action lists.

## Acceptance

- `scripts/gradlew-locked :core:sync:test` green; CI green.
- No I/O, no `System.currentTimeMillis()`, no coroutines in the planner package.

## Out of scope

The engine, file I/O, ledger (T-06).
