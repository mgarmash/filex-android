package io.github.mgarmash.filex.data.syncstore

import androidx.room.withTransaction
import io.github.mgarmash.filex.data.db.BaselineDao
import io.github.mgarmash.filex.data.db.BaselineRow
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinDao
import io.github.mgarmash.filex.data.db.SyncIssueDao
import io.github.mgarmash.filex.data.db.SyncIssueRow
import io.github.mgarmash.filex.sync.PinSyncState
import io.github.mgarmash.filex.sync.SyncIssue
import io.github.mgarmash.filex.sync.SyncStateStore
import io.github.mgarmash.filex.sync.plan.Baseline
import io.github.mgarmash.filex.sync.plan.BaselineEntry

/** Room-backed sync journal. The `has_baseline` pin flag distinguishes a first run from an empty baseline. */
class RoomSyncStateStore(
    private val database: FilexDatabase,
    private val pinDao: PinDao = database.pinDao(),
    private val baselineDao: BaselineDao = database.baselineDao(),
    private val syncIssueDao: SyncIssueDao = database.syncIssueDao(),
) : SyncStateStore {
    override suspend fun loadBaseline(pinId: Long): Baseline? {
        val pin = pinDao.get(pinId) ?: return null
        if (!pin.hasBaseline) return null
        return baselineDao.load(pinId).associate { row ->
            row.rel to BaselineEntry(local = row.localSig, remote = row.remoteSig, isDir = row.isDir)
        }
    }

    override suspend fun saveBaseline(pinId: Long, baseline: Baseline) {
        val baselineRows = baseline.toSortedMap().map { (rel, entry) ->
            BaselineRow(
                pinId = pinId,
                rel = rel,
                localSig = entry.local,
                remoteSig = entry.remote,
                isDir = entry.isDir,
            )
        }
        database.withTransaction {
            baselineDao.replaceAll(pinId, baselineRows)
            pinDao.setHasBaseline(pinId, true)
        }
    }

    override suspend fun loadPinState(pinId: Long): PinSyncState {
        val pin = pinDao.get(pinId) ?: return PinSyncState()
        return PinSyncState(
            cursor = pin.cursor,
            lastFullWalkAt = pin.lastFullWalkAt ?: 0L,
            holding = pin.holding,
            heldCount = pin.heldCount,
        )
    }

    override suspend fun savePinState(pinId: Long, state: PinSyncState) {
        pinDao.updateSyncState(
            pinId = pinId,
            cursor = state.cursor,
            lastFullWalkAt = state.lastFullWalkAt,
            holding = state.holding,
            heldCount = state.heldCount,
        )
    }

    override suspend fun replaceIssues(pinId: Long, issues: List<SyncIssue>) {
        syncIssueDao.replaceForPin(
            pinId,
            issues.map { issue ->
                SyncIssueRow(
                    pinId = pinId,
                    rel = issue.rel,
                    kind = issue.kind,
                    detail = issue.detail,
                    createdAt = issue.createdAt,
                )
            },
        )
    }
}
