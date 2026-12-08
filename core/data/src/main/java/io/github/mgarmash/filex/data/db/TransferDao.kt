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
        WHERE id = :id AND state IN ('QUEUED', 'RUNNING')
        """,
    )
    suspend fun updateState(id: Long, state: TransferState, bytesDone: Long, error: String?, updatedAt: Long): Int

    @Query("UPDATE transfers SET work_id = :workId, updated_at = :updatedAt WHERE id = :id")
    suspend fun attachWork(id: Long, workId: String?, updatedAt: Long)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM transfers WHERE state IN ('DONE', 'FAILED', 'CANCELLED')")
    suspend fun clearFinished()

    @Query("UPDATE transfers SET state = 'QUEUED', error = NULL, updated_at = :updatedAt WHERE id = :id AND state IN ('FAILED', 'CANCELLED')")
    suspend fun requeueFinished(id: Long, updatedAt: Long): Int

    @Query("UPDATE transfers SET state = 'CANCELLED', updated_at = :updatedAt WHERE id = :id AND state IN ('QUEUED', 'RUNNING')")
    suspend fun markCancelled(id: Long, updatedAt: Long): Int

    @Query("UPDATE transfers SET state = 'QUEUED', updated_at = :updatedAt WHERE id = :id AND state = 'RUNNING'")
    suspend fun requeueRunning(id: Long, updatedAt: Long): Int

    @Query("UPDATE transfers SET size = :size, remote_sig = :remoteSig, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateRemoteMetadata(id: Long, size: Long, remoteSig: String?, updatedAt: Long)
}
