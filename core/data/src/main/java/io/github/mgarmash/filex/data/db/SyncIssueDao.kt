package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SyncIssueDao {
    @Insert
    abstract suspend fun insert(issue: SyncIssueRow): Long

    @Insert
    abstract suspend fun insertAll(issues: List<SyncIssueRow>)

    @Query("SELECT * FROM sync_issues WHERE account_id = :accountId AND pin_id = :pinId ORDER BY created_at ASC, id ASC")
    abstract fun observeForPin(accountId: AccountId, pinId: Long): Flow<List<SyncIssueRow>>

    @Query("SELECT * FROM sync_issues WHERE account_id = :accountId AND pin_id = :pinId ORDER BY created_at ASC, id ASC")
    abstract suspend fun loadForPin(accountId: AccountId, pinId: Long): List<SyncIssueRow>

    @Transaction
    open suspend fun replaceForPin(accountId: AccountId, pinId: Long, issues: List<SyncIssueRow>) {
        deleteForPin(accountId, pinId)
        insertAll(issues.map { it.copy(accountId = accountId, pinId = pinId) })
    
    }

    @Query("SELECT COUNT(*) FROM sync_issues WHERE account_id = :accountId AND pin_id = :pinId")
    abstract suspend fun count(accountId: AccountId, pinId: Long): Long

    @Query("DELETE FROM sync_issues WHERE account_id = :accountId AND pin_id = :pinId")
    abstract suspend fun deleteForPin(accountId: AccountId, pinId: Long)
    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    fun observeForPin(pinId: Long): Flow<List<SyncIssueRow>> = observeForPin(LEGACY_ACCOUNT_ID, pinId)
    suspend fun loadForPin(pinId: Long): List<SyncIssueRow> = loadForPin(LEGACY_ACCOUNT_ID, pinId)
    suspend fun replaceForPin(pinId: Long, issues: List<SyncIssueRow>) = replaceForPin(LEGACY_ACCOUNT_ID, pinId, issues)
    suspend fun count(pinId: Long): Long = count(LEGACY_ACCOUNT_ID, pinId)
    suspend fun deleteForPin(pinId: Long) = deleteForPin(LEGACY_ACCOUNT_ID, pinId)

}
