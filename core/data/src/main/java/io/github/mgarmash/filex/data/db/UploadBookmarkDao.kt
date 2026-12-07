package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface UploadBookmarkDao {
    @Upsert
    suspend fun save(bookmark: UploadBookmarkRow)

    @Query("SELECT * FROM upload_bookmarks WHERE `key` = :key")
    suspend fun find(key: String): UploadBookmarkRow?

    @Query("DELETE FROM upload_bookmarks WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("SELECT COUNT(*) FROM upload_bookmarks")
    suspend fun count(): Long
}
