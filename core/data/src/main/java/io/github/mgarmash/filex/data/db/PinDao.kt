package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.flow.Flow

@Dao
interface PinDao {
    @Insert
    suspend fun insert(pin: PinRow): Long

    @Delete
    suspend fun delete(pin: PinRow)

    @Query("DELETE FROM pins WHERE account_id = :accountId AND id = :pinId")
    suspend fun deleteById(accountId: AccountId, pinId: Long)

    /** Aggregate read-only query for UI surfaces that intentionally span accounts. */
    @Query("SELECT * FROM pins ORDER BY created_at ASC, id ASC")
    fun observeAll(): Flow<List<PinRow>>

    @Query("SELECT * FROM pins WHERE account_id = :accountId ORDER BY created_at ASC, id ASC")
    fun observeForAccount(accountId: AccountId): Flow<List<PinRow>>

    @Query("SELECT * FROM pins WHERE account_id = :accountId AND id = :pinId")
    suspend fun get(accountId: AccountId, pinId: Long): PinRow?

    @Query("SELECT * FROM pins WHERE account_id = :accountId AND id = :pinId")
    fun observeById(accountId: AccountId, pinId: Long): Flow<PinRow?>

    @Query("SELECT * FROM pins WHERE account_id = :accountId AND remote_path = :path")
    suspend fun getByPath(accountId: AccountId, path: String): PinRow?

    @Query(
        """
        SELECT * FROM pins
        WHERE account_id = :accountId
          AND substr(:path, 1, length(remote_path)) = remote_path
          AND (
            length(:path) = length(remote_path)
            OR substr(remote_path, length(remote_path), 1) = '/'
            OR substr(:path, length(remote_path) + 1, 1) = '/'
          )
        ORDER BY length(remote_path) DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun findCovering(accountId: AccountId, path: String): PinRow?

    @Query(
        """
        SELECT * FROM pins
        WHERE account_id = :accountId
          AND remote_path != :prefix
          AND substr(remote_path, 1, length(:prefix)) = :prefix
          AND (
            substr(:prefix, length(:prefix), 1) = '/'
            OR substr(remote_path, length(:prefix) + 1, 1) = '/'
          )
        ORDER BY length(remote_path) ASC, id ASC
        """,
    )
    suspend fun findInside(accountId: AccountId, prefix: String): List<PinRow>

    @Query("UPDATE pins SET status = :status, status_detail = :statusDetail WHERE account_id = :accountId AND id = :pinId")
    suspend fun updateStatus(accountId: AccountId, pinId: Long, status: PinStatus, statusDetail: String?)

    @Query("UPDATE pins SET last_success_at = :lastSuccessAt, last_run_json = :lastRunJson WHERE account_id = :accountId AND id = :pinId")
    suspend fun updateRunResult(accountId: AccountId, pinId: Long, lastSuccessAt: Long?, lastRunJson: String?)

    @Query(
        """
        UPDATE pins
        SET cursor = :cursor,
            last_full_walk_at = :lastFullWalkAt,
            holding = :holding,
            held_count = :heldCount
        WHERE account_id = :accountId AND id = :pinId
        """,
    )
    suspend fun updateSyncState(
        accountId: AccountId,
        pinId: Long,
        cursor: String?,
        lastFullWalkAt: Long?,
        holding: Boolean,
        heldCount: Int,
    )

    @Query("UPDATE pins SET holding = :holding, held_count = :heldCount WHERE account_id = :accountId AND id = :pinId")
    suspend fun updateHold(accountId: AccountId, pinId: Long, holding: Boolean, heldCount: Int)

    @Query("UPDATE pins SET local_bytes = :localBytes WHERE account_id = :accountId AND id = :pinId")
    suspend fun updateLocalBytes(accountId: AccountId, pinId: Long, localBytes: Long)

    @Query("UPDATE pins SET has_baseline = :hasBaseline WHERE account_id = :accountId AND id = :pinId")
    suspend fun setHasBaseline(accountId: AccountId, pinId: Long, hasBaseline: Boolean)

    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    suspend fun get(pinId: Long): PinRow? = get(LEGACY_ACCOUNT_ID, pinId)
    fun observeById(pinId: Long): Flow<PinRow?> = observeById(LEGACY_ACCOUNT_ID, pinId)
    suspend fun getByPath(path: String): PinRow? = getByPath(LEGACY_ACCOUNT_ID, path)
    suspend fun findCovering(path: String): PinRow? = findCovering(LEGACY_ACCOUNT_ID, path)
    suspend fun findInside(prefix: String): List<PinRow> = findInside(LEGACY_ACCOUNT_ID, prefix)
    suspend fun updateStatus(pinId: Long, status: PinStatus, statusDetail: String?) = updateStatus(LEGACY_ACCOUNT_ID, pinId, status, statusDetail)
    suspend fun updateRunResult(pinId: Long, lastSuccessAt: Long?, lastRunJson: String?) = updateRunResult(LEGACY_ACCOUNT_ID, pinId, lastSuccessAt, lastRunJson)
    suspend fun updateSyncState(pinId: Long, cursor: String?, lastFullWalkAt: Long?, holding: Boolean, heldCount: Int) =
        updateSyncState(LEGACY_ACCOUNT_ID, pinId, cursor, lastFullWalkAt, holding, heldCount)
    suspend fun updateHold(pinId: Long, holding: Boolean, heldCount: Int) = updateHold(LEGACY_ACCOUNT_ID, pinId, holding, heldCount)
    suspend fun updateLocalBytes(pinId: Long, localBytes: Long) = updateLocalBytes(LEGACY_ACCOUNT_ID, pinId, localBytes)
    suspend fun setHasBaseline(pinId: Long, hasBaseline: Boolean) = setHasBaseline(LEGACY_ACCOUNT_ID, pinId, hasBaseline)
    suspend fun deleteById(pinId: Long) = deleteById(LEGACY_ACCOUNT_ID, pinId)
}
