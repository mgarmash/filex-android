package io.github.mgarmash.filex.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object FilexMigrations {
    /** Adds transfer metadata needed to resume downloads safely and retries uploads conditionally. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE transfers ADD COLUMN mime TEXT")
            db.execSQL("ALTER TABLE transfers ADD COLUMN remote_sig TEXT")
            db.execSQL("ALTER TABLE transfers ADD COLUMN expect TEXT")
        }
    }
}
