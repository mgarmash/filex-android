package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PinDao {
    @Insert
    suspend fun insert(pin: PinRow): Long

    @Delete
    suspend fun delete(pin: PinRow)

    @Query("DELETE FROM pins WHERE id = :pinId")
    suspend fun deleteById(pinId: Long)

    @Query("SELECT * FROM pins ORDER BY created_at ASC, id ASC")
    fun observeAll(): Flow<List<PinRow>>

    @Query("SELECT * FROM pins WHERE id = :pinId")
    suspend fun get(pinId: Long): PinRow?

    @Query("SELECT * FROM pins WHERE id = :pinId")
    fun observeById(pinId: Long): Flow<PinRow?>

    @Query("SELECT * FROM pins WHERE remote_path = :path")
    suspend fun getByPath(path: String): PinRow?

    @Query(
        """
        SELECT * FROM pins
        WHERE substr(:path, 1, length(remote_path)) = remote_path
          AND (
            length(:path) = length(remote_path)
            OR substr(remote_path, length(remote_path), 1) = '/'
            OR substr(:path, length(remote_path) + 1, 1) = '/'
          )
        ORDER BY length(remote_path) DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun findCovering(path: String): PinRow?

    @Query(
        """
        SELECT * FROM pins
        WHERE remote_path != :prefix
          AND substr(remote_path, 1, length(:prefix)) = :prefix
          AND (
            substr(:prefix, length(:prefix), 1) = '/'
            OR substr(remote_path, length(:prefix) + 1, 1) = '/'
          )
        ORDER BY length(remote_path) ASC, id ASC
        """,
    )
    suspend fun findInside(prefix: String): List<PinRow>

    @Query("UPDATE pins SET status = :status, status_detail = :statusDetail WHERE id = :pinId")
    suspend fun updateStatus(pinId: Long, status: PinStatus, statusDetail: String?)

    @Query("UPDATE pins SET last_success_at = :lastSuccessAt, last_run_json = :lastRunJson WHERE id = :pinId")
    suspend fun updateRunResult(pinId: Long, lastSuccessAt: Long?, lastRunJson: String?)

    @Query(
        """
        UPDATE pins
        SET cursor = :cursor,
            last_full_walk_at = :lastFullWalkAt,
            holding = :holding,
            held_count = :heldCount
        WHERE id = :pinId
        """,
    )
    suspend fun updateSyncState(
        pinId: Long,
        cursor: String?,
        lastFullWalkAt: Long?,
        holding: Boolean,
        heldCount: Int,
    )

    @Query("UPDATE pins SET holding = :holding, held_count = :heldCount WHERE id = :pinId")
    suspend fun updateHold(pinId: Long, holding: Boolean, heldCount: Int)

    @Query("UPDATE pins SET local_bytes = :localBytes WHERE id = :pinId")
    suspend fun updateLocalBytes(pinId: Long, localBytes: Long)

    @Query("UPDATE pins SET has_baseline = :hasBaseline WHERE id = :pinId")
    suspend fun setHasBaseline(pinId: Long, hasBaseline: Boolean)
}
