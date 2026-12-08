package io.github.mgarmash.filex.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        RemoteEntryRow::class,
        FolderFetchRow::class,
        PinRow::class,
        BaselineRow::class,
        SyncIssueRow::class,
        TransferRow::class,
        UploadBookmarkRow::class,
        ShareCacheRow::class,
        NotifStateRow::class,
        ShownNotificationRow::class,
        LogEventRow::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(DbTypeConverters::class)
abstract class FilexDatabase : RoomDatabase() {
    abstract fun remoteEntryDao(): RemoteEntryDao
    abstract fun pinDao(): PinDao
    abstract fun baselineDao(): BaselineDao
    abstract fun syncIssueDao(): SyncIssueDao
    abstract fun transferDao(): TransferDao
    abstract fun uploadBookmarkDao(): UploadBookmarkDao
    abstract fun shareDao(): ShareDao
    abstract fun notifStateDao(): NotifStateDao
    abstract fun shownNotificationDao(): ShownNotificationDao
    abstract fun logEventDao(): LogEventDao

    companion object {
        const val NAME = "filex.db"

        @Volatile
        private var instance: FilexDatabase? = null

        fun get(context: Context): FilexDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FilexDatabase::class.java,
                NAME,
            )
                .addMigrations(FilexMigrations.MIGRATION_1_2)
                .build().also { instance = it }
        }

        internal fun closeInstance() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
