package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID

@Dao
interface ShownNotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(row: ShownNotificationRow): Long

    @Query("SELECT EXISTS(SELECT 1 FROM shown_notifications WHERE account_id = :accountId AND id = :id)")
    suspend fun exists(accountId: AccountId, id: Long): Boolean

    @Query("DELETE FROM shown_notifications WHERE account_id = :accountId AND shown_at < :before")
    suspend fun pruneOlderThan(accountId: AccountId, before: Long): Int

    @Query("SELECT COUNT(*) FROM shown_notifications WHERE account_id = :accountId")
    suspend fun count(accountId: AccountId): Long

    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    suspend fun exists(id: Long): Boolean = exists(LEGACY_ACCOUNT_ID, id)
    suspend fun pruneOlderThan(before: Long): Int = pruneOlderThan(LEGACY_ACCOUNT_ID, before)
    suspend fun count(): Long = count(LEGACY_ACCOUNT_ID)
}
