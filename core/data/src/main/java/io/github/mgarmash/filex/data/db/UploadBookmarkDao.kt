package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID

@Dao
interface UploadBookmarkDao {
    @Upsert
    suspend fun save(bookmark: UploadBookmarkRow)

    @Query("SELECT * FROM upload_bookmarks WHERE account_id = :accountId AND `key` = :key")
    suspend fun find(accountId: AccountId, key: String): UploadBookmarkRow?

    @Query("DELETE FROM upload_bookmarks WHERE account_id = :accountId AND `key` = :key")
    suspend fun delete(accountId: AccountId, key: String)

    @Query("SELECT COUNT(*) FROM upload_bookmarks WHERE account_id = :accountId")
    suspend fun count(accountId: AccountId): Long

    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    suspend fun find(key: String): UploadBookmarkRow? = find(LEGACY_ACCOUNT_ID, key)
    suspend fun delete(key: String) = delete(LEGACY_ACCOUNT_ID, key)
    suspend fun count(): Long = count(LEGACY_ACCOUNT_ID)
}
