package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.flow.Flow

@Dao
abstract class ShareDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(shares: List<ShareCacheRow>)

    @Transaction
    open suspend fun replaceAll(accountId: AccountId, shares: List<ShareCacheRow>) {
        deleteAll(accountId)
        upsertAll(shares.map { it.copy(accountId = accountId) })
    
    }

    @Query("SELECT * FROM shares_cache WHERE account_id = :accountId ORDER BY created_at DESC, id DESC")
    abstract fun observeMine(accountId: AccountId): Flow<List<ShareCacheRow>>

    @Query("SELECT * FROM shares_cache WHERE account_id = :accountId AND id = :id")
    abstract suspend fun get(accountId: AccountId, id: Long): ShareCacheRow?

    @Query("DELETE FROM shares_cache WHERE account_id = :accountId AND id = :id")
    abstract suspend fun delete(accountId: AccountId, id: Long)

    @Query("DELETE FROM shares_cache WHERE account_id = :accountId")
    abstract suspend fun deleteAll(accountId: AccountId)

    @Query("SELECT COUNT(*) FROM shares_cache WHERE account_id = :accountId")
    abstract suspend fun count(accountId: AccountId): Long
    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    suspend fun replaceAll(shares: List<ShareCacheRow>) = replaceAll(LEGACY_ACCOUNT_ID, shares)
    fun observeMine(): Flow<List<ShareCacheRow>> = observeMine(LEGACY_ACCOUNT_ID)
    suspend fun get(id: Long): ShareCacheRow? = get(LEGACY_ACCOUNT_ID, id)
    suspend fun delete(id: Long) = delete(LEGACY_ACCOUNT_ID, id)
    suspend fun deleteAll() = deleteAll(LEGACY_ACCOUNT_ID)
    suspend fun count(): Long = count(LEGACY_ACCOUNT_ID)

}
