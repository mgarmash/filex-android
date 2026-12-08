package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID

@Dao
interface NotifStateDao {
    @Upsert
    suspend fun save(state: NotifStateRow)

    @Query("SELECT * FROM notif_state WHERE account_id = :accountId")
    suspend fun get(accountId: AccountId): NotifStateRow?

    @Query("UPDATE notif_state SET last_seen_id = :lastSeenId, last_poll_at = :lastPollAt WHERE account_id = :accountId")
    suspend fun update(accountId: AccountId, lastSeenId: Long, lastPollAt: Long)

    @Query("DELETE FROM notif_state WHERE account_id = :accountId")
    suspend fun clear(accountId: AccountId)

    // TODO(T-22): remove legacy single-account DAO shims when all callers pass AccountId.
    suspend fun get(): NotifStateRow? = get(LEGACY_ACCOUNT_ID)
    suspend fun update(lastSeenId: Long, lastPollAt: Long) = update(LEGACY_ACCOUNT_ID, lastSeenId, lastPollAt)
    suspend fun clear() = clear(LEGACY_ACCOUNT_ID)
}
