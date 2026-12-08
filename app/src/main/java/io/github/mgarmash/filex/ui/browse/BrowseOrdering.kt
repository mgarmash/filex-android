package io.github.mgarmash.filex.ui.browse

import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.data.settings.BrowseSortDirection
import io.github.mgarmash.filex.data.settings.BrowseSortField
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry

fun sortBrowseEntries(entries: List<RemoteEntry>, sort: BrowseSort): List<RemoteEntry> =
    entries.sortedWith { left, right ->
        val typeOrder = compareValues(typeRank(left), typeRank(right))
        if (typeOrder != 0) return@sortedWith typeOrder

        val primary = when (sort.field) {
            BrowseSortField.NAME -> compareNames(left, right)
            BrowseSortField.MODIFIED -> compareValues(left.lastModified, right.lastModified)
            BrowseSortField.SIZE -> compareValues(left.size, right.size)
        }
        val directed = if (sort.direction == BrowseSortDirection.ASCENDING) primary else -primary
        if (directed != 0) {
            directed
        } else {
            compareValues(left.path.toString(), right.path.toString())
        }
    }

fun thumbnailUrl(serverBaseUrl: String?, thumbUrl: String?, accountId: AccountId): String? {
    val base = serverBaseUrl?.trimEnd('/')?.takeUnless { it.isEmpty() } ?: return null
    val suffix = thumbUrl?.takeIf { it.startsWith("/") } ?: return null
    return base + suffix + "#account=" + android.net.Uri.encode(accountId.value)
}

private fun typeRank(entry: RemoteEntry): Int = when (entry.type) {
    EntryType.DIR -> 0
    EntryType.FILE -> 1
}

private fun compareNames(left: RemoteEntry, right: RemoteEntry): Int {
    val insensitive = left.path.name.compareTo(right.path.name, ignoreCase = true)
    return if (insensitive != 0) insensitive else left.path.name.compareTo(right.path.name)
}
