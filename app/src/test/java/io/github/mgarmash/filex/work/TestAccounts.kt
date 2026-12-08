package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID

fun insertLegacyAccountPlaceholder(database: FilexDatabase) {
    database.openHelper.writableDatabase.execSQL(
        "INSERT OR IGNORE INTO accounts " +
            "(id, server_url, user_id, email, username, locale, display_name, server_info_json, server_info_fetched_at, created_at, last_used_at) " +
            "VALUES ('${LEGACY_ACCOUNT_ID.value}', '', 0, '', '', NULL, NULL, NULL, NULL, 0, 0)",
    )
}
