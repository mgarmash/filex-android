package io.github.mgarmash.filex.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class RemoteEntryDao {
    @Query(
        """
        SELECT * FROM remote_entries
        WHERE parent = :parent
        ORDER BY CASE WHEN type = 'DIR' THEN 0 ELSE 1 END, name COLLATE NOCASE ASC, path ASC
        """,
    )
    abstract fun observeChildren(parent: String): Flow<List<RemoteEntryRow>>

    @Transaction
    open suspend fun replaceChildren(parent: String, rows: List<RemoteEntryRow>, fetchedAt: Long, readOnly: Boolean = false) {
        deleteChildren(parent)
        insertAll(rows)
        upsertFolderFetch(FolderFetchRow(parent = parent, fetchedAt = fetchedAt, readOnly = readOnly))
    }

    @Query("SELECT * FROM remote_entries WHERE path = :path")
    abstract suspend fun get(path: String): RemoteEntryRow?

    @Query("SELECT * FROM folder_fetches WHERE parent = :parent")
    abstract suspend fun getFolderFetch(parent: String): FolderFetchRow?

    @Query("SELECT * FROM folder_fetches WHERE parent = :parent")
    abstract fun observeFolderFetch(parent: String): Flow<FolderFetchRow?>

    @Query("DELETE FROM remote_entries WHERE parent = :parent")
    protected abstract suspend fun deleteChildren(parent: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertAll(rows: List<RemoteEntryRow>)

    @Upsert
    protected abstract suspend fun upsertFolderFetch(row: FolderFetchRow)
}
