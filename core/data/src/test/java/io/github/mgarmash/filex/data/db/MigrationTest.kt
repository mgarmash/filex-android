package io.github.mgarmash.filex.data.db

import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @Test
    fun migration1To2AddsTransferResumeMetadata() {
        val sqlite = SQLiteDatabase.create(null)
        sqlite.execSQL(
            """
            CREATE TABLE transfers (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                direction TEXT NOT NULL,
                remote_path TEXT NOT NULL,
                local_uri TEXT NOT NULL,
                display_name TEXT NOT NULL,
                size INTEGER NOT NULL,
                bytes_done INTEGER NOT NULL,
                state TEXT NOT NULL,
                error TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                work_id TEXT,
                purpose TEXT NOT NULL
            )
            """.trimIndent(),
        )
        val support = sqlite.asSupportDatabase()

        FilexMigrations.MIGRATION_1_2.migrate(support)

        val columns = mutableSetOf<String>()
        support.query("PRAGMA table_info(transfers)").use { cursor ->
            while (cursor.moveToNext()) columns += cursor.getString(1)
        }
        assertTrue("mime" in columns)
        assertTrue("remote_sig" in columns)
        assertTrue("expect" in columns)
        sqlite.close()
    }

    /** Small dynamic adapter: the migration itself only needs execSQL, and this test only needs query/close. */
    private fun SQLiteDatabase.asSupportDatabase(): SupportSQLiteDatabase = Proxy.newProxyInstance(
        SupportSQLiteDatabase::class.java.classLoader,
        arrayOf(SupportSQLiteDatabase::class.java),
    ) { _, method, args ->
        when (method.name) {
            "execSQL" -> {
                if (args == null || args.size == 1) {
                    execSQL(args!![0] as String)
                } else {
                    execSQL(args[0] as String, args[1] as Array<out Any?>)
                }
                null
            }
            "query" -> rawQuery(args!![0] as String, null)
            "close" -> {
                close()
                null
            }
            "isOpen" -> isOpen
            "getVersion" -> version
            "setVersion" -> {
                version = args!![0] as Int
                null
            }
            "toString" -> "MigrationTestSupportDatabase"
            else -> throw UnsupportedOperationException("${method.name} is not needed by this migration test")
        }
    } as SupportSQLiteDatabase
}
