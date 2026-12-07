package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ShownNotificationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(row: ShownNotificationRow): Long

    @Query("SELECT EXISTS(SELECT 1 FROM shown_notifications WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("DELETE FROM shown_notifications WHERE shown_at < :before")
    suspend fun pruneOlderThan(before: Long): Int

    @Query("SELECT COUNT(*) FROM shown_notifications")
    suspend fun count(): Long
}
