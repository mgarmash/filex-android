package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface NotifStateDao {
    @Upsert
    suspend fun save(state: NotifStateRow)

    @Query("SELECT * FROM notif_state WHERE id = 1")
    suspend fun get(): NotifStateRow?

    @Query("UPDATE notif_state SET last_seen_id = :lastSeenId, last_poll_at = :lastPollAt WHERE id = 1")
    suspend fun update(lastSeenId: Long, lastPollAt: Long)

    @Query("DELETE FROM notif_state")
    suspend fun clear()
}
