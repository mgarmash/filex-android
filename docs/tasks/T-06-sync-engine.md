# T-06 Sync engine, ledger and JVM local file system

Epic: #3. Requirements: FR-5, NFR-4, NFR-6. Scenarios: A-1, A-2, A-3, A-4,
A-5, A-9, A-10. Depends on: T-03. Parallel with T-05, T-07 (uses only
interfaces, no `:core:api`).

## Goal

`SyncEngine.run()` of ADR-0004 with every precondition, the ledger with
checkpoints, `JvmLocalFs`, and the in-memory fakes, covered by the ADR-0004
test matrix E-1..E-16.

## Reference

filex v0.62.1 `backend/internal/filesync/engine.go`, `ledger.go`,
`snapshot.go`, `hold.go`, `engine_test.go`, `engine_safety_test.go`,
`race_test.go` (clone at `/tmp/filex-v0.62.1`). Port the logic of `Run`,
`runFile`, `applyPlan`, `apply`, `resolveConflict`, `freeSideName`,
`fitName`, `sameFileContent`, `stillAsPlanned`, `download/fetch/install`,
`ensureRemoteParent`, `expectFor`, `uploaded`, the ledger (`settle`,
`settleSide`, `keepInStep`, `checkpoint`, `resolvePending`, `save`) with
"Ported from" headers. Skip: OS locks, names mapping (`localnames.go`), live
watching, targeted passes, legacy trash, rate limiting, windows, progress text.

## Scope

- Interfaces `RemoteFs`, `LocalFs`, `SyncStateStore` exactly as
  docs/ARCHITECTURE.md; typed exceptions `RemoteRootMissing`,
  `RemoteUnavailable(cause)`, `AuthFailure`, `PreconditionFailed`,
  `LocalChanged`, `SizeMismatch`.
- `JvmLocalFs(root: File)`: walk (regular files and dirs only; skip names
  starting with `.filex-part-`; rel with `/`), signature, temp files,
  `install` = `FileChannel.force(true)` on the temp, `Files.move(ATOMIC_MOVE,
  REPLACE_EXISTING)`, `setLastModified(remoteMod)` when > 0; delete (files;
  dirs only when empty of tracked entries); `sameContent` with 64 KiB buffers.
  Reject any rel containing `..` or starting with `/`.
- `SyncEngine.run(pin: PinSpec, mode)` per ADR-0004 "Engine run" including:
  first-run detection, missing-mirror guard, `changes` shortcut (SCHEDULED
  only; 24 h full-walk safety net; cursor saved only after a successful pass),
  hold, the three phases, transfer concurrency via a `Semaphore`, per-action
  preconditions, conflict resolution with `freeSideName` (checks local dir and
  the remote snapshot, ` (2)`, ` (3)`…, 255-byte fit keeping marker +
  extension, max 10 000), ledger checkpoints (every 50 settled or 15 s via the
  injected clock), `finally { withContext(NonCancellable) { withTimeout(5s) { resolvePending; save } } }`.
- `PinSpec(id, remoteRoot: RemotePath-like string, isFile)`. File pins: port
  `runFile` (one-entry snapshots keyed by the file name).
- `RunResult` = the desktop `pass` fields (planned, applied, uploaded,
  downloaded, removedHere, removedServer, conflicts, identical, held, failed,
  durationMs) + `status` + `issues`.
- `SyncListener` callbacks: `onPhase(phase, done, total, bytesDone, bytesTotal)`,
  `onIssue(issue)`; throttled to at most 4 calls/s for progress.
- Fakes in `src/testFixtures` or a `fake` package in main (so `:core:data`
  and `:app` tests can reuse them): `FakeRemoteFs` (in-memory tree with
  server-assigned mtimes from a fake clock; failure injection hooks: fail Nth
  call of an op, cut a download after K bytes, 404 root, IOException on list,
  412 on upload when the server file changed since `expect`, 202-body/short
  body on download, cancel hook at a named point), `InMemoryStateStore`.

## Tests

Every row E-1..E-16 of the ADR-0004 test matrix, plus ports of
`engine_safety_test.go` (7 tests) and the relevant `engine_test.go` cases
(first run union, delete propagation, edit beats delete, interrupted first run
resumes without conflicts, conflict copy both sides and remembered). Use
`runTest` with a `StandardTestDispatcher` for determinism; real temp dirs.

## Acceptance

- `scripts/gradlew-locked :core:sync:test` green; CI green.
- A review can map each matrix row to a named test (`E1_firstRunUnionMerge`, …).
- No Android imports in `:core:sync`.

## Out of scope

Room-backed store and `ApiRemoteFs` (T-10), workers and UI (T-11).
