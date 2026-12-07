package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {
    @Insert
    suspend fun insert(transfer: TransferRow): Long

    @Query("SELECT * FROM transfers ORDER BY created_at ASC, id ASC")
    fun observeQueue(): Flow<List<TransferRow>>

    @Query("SELECT * FROM transfers WHERE id = :id")
    suspend fun get(id: Long): TransferRow?

    @Query("SELECT * FROM transfers WHERE state = 'QUEUED' ORDER BY created_at ASC, id ASC LIMIT 1")
    suspend fun nextQueued(): TransferRow?

    @Query("UPDATE transfers SET bytes_done = :bytesDone, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateProgress(id: Long, bytesDone: Long, updatedAt: Long)

    @Query(
        """
        UPDATE transfers
        SET state = :state,
            bytes_done = :bytesDone,
            error = :error,
            updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateState(id: Long, state: TransferState, bytesDone: Long, error: String?, updatedAt: Long)

    @Query("UPDATE transfers SET work_id = :workId, updated_at = :updatedAt WHERE id = :id")
    suspend fun attachWork(id: Long, workId: String?, updatedAt: Long)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun delete(id: Long)
}
