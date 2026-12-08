package io.github.mgarmash.filex.ui.browse

import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.data.settings.BrowseSortDirection
import io.github.mgarmash.filex.data.settings.BrowseSortField
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseOrderingTest {
    @Test
    fun foldersStayFirstInEverySortDirection() {
        val entries = listOf(
            entry("z-file", EntryType.FILE, size = 1L, modified = 3L),
            entry("a-folder", EntryType.DIR, size = 0L, modified = 1L),
            entry("b-file", EntryType.FILE, size = 99L, modified = 2L),
        )

        for (field in BrowseSortField.entries) {
            for (direction in BrowseSortDirection.entries) {
                val sorted = sortBrowseEntries(entries, BrowseSort(field, direction))
                assertEquals("a-folder", sorted.first().path.name)
            }
        }
    }

    @Test
    fun nameSortIsCaseInsensitiveWithAStablePathTieBreak() {
        val entries = listOf(
            entry("zeta", EntryType.FILE),
            entry("Alpha", EntryType.FILE),
            entry("beta", EntryType.FILE),
        )

        val sorted = sortBrowseEntries(entries, BrowseSort())

        assertEquals(listOf("Alpha", "beta", "zeta"), sorted.map { it.path.name })
    }

    private fun entry(
        name: String,
        type: EntryType,
        size: Long = 0L,
        modified: Long = 0L,
    ): RemoteEntry = RemoteEntry(
        path = RemotePath.parse("Files://docs/$name"),
        type = type,
        size = size,
        lastModified = modified,
        nodeId = 0L,
        mimeType = null,
        thumbUrl = null,
    )
}
