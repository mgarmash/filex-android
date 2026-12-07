package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SyncIssueDao {
    @Insert
    abstract suspend fun insert(issue: SyncIssueRow): Long

    @Insert
    abstract suspend fun insertAll(issues: List<SyncIssueRow>)

    @Query("SELECT * FROM sync_issues WHERE pin_id = :pinId ORDER BY created_at ASC, id ASC")
    abstract fun observeForPin(pinId: Long): Flow<List<SyncIssueRow>>

    @Query("SELECT * FROM sync_issues WHERE pin_id = :pinId ORDER BY created_at ASC, id ASC")
    abstract suspend fun loadForPin(pinId: Long): List<SyncIssueRow>

    @Transaction
    open suspend fun replaceForPin(pinId: Long, issues: List<SyncIssueRow>) {
        deleteForPin(pinId)
        insertAll(issues.map { it.copy(pinId = pinId) })
    }

    @Query("SELECT COUNT(*) FROM sync_issues WHERE pin_id = :pinId")
    abstract suspend fun count(pinId: Long): Long

    @Query("DELETE FROM sync_issues WHERE pin_id = :pinId")
    abstract suspend fun deleteForPin(pinId: Long)
}
