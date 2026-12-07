package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ShareDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(shares: List<ShareCacheRow>)

    @Transaction
    open suspend fun replaceAll(shares: List<ShareCacheRow>) {
        deleteAll()
        upsertAll(shares)
    }

    @Query("SELECT * FROM shares_cache ORDER BY created_at DESC, id DESC")
    abstract fun observeMine(): Flow<List<ShareCacheRow>>

    @Query("SELECT * FROM shares_cache WHERE id = :id")
    abstract suspend fun get(id: Long): ShareCacheRow?

    @Query("DELETE FROM shares_cache WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("DELETE FROM shares_cache")
    abstract suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM shares_cache")
    abstract suspend fun count(): Long
}
