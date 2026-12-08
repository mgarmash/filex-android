package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import app.cash.turbine.test
import io.github.mgarmash.filex.model.EntryType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteEntryDaoTest {
    private lateinit var db: FilexDatabase
    private lateinit var dao: RemoteEntryDao

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
        dao = db.remoteEntryDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observeChildrenOrdersDirectoriesFirstThenNamesCaseInsensitively() = runTest {
        val parent = "a://docs"
        dao.replaceChildren(
            parent,
            listOf(
                testRemoteEntry(parent, "zeta"),
                testRemoteEntry(parent, "zdir", EntryType.DIR),
                testRemoteEntry(parent, "Alpha"),
                testRemoteEntry(parent, "adir", EntryType.DIR),
                testRemoteEntry(parent, "aa"),
                testRemoteEntry(parent, "Beta"),
            ),
            fetchedAt = 10L,
        )

        dao.observeChildren(parent).test {
            assertEquals(
                listOf("adir", "zdir", "aa", "Alpha", "Beta", "zeta"),
                awaitItem().map { it.name },
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun replaceChildrenIsAtomicForObservers() = runTest {
        val parent = "a://docs"
        val oldRow = testRemoteEntry(parent, "old")
        val newRow = testRemoteEntry(parent, "new")
        dao.replaceChildren(parent, listOf(oldRow), fetchedAt = 10L)

        dao.observeChildren(parent).test {
            assertEquals(listOf(oldRow), awaitItem())
            dao.replaceChildren(parent, listOf(newRow), fetchedAt = 20L)
            assertEquals(listOf(newRow), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun replaceChildrenDeletesOnlyTheFolderAndUpsertsFetchRow() = runTest {
        val parent = "a://docs"
        val other = "a://other"
        val stale = testRemoteEntry(parent, "stale")
        val fresh = testRemoteEntry(parent, "fresh")
        val otherRow = testRemoteEntry(other, "kept")
        dao.replaceChildren(parent, listOf(stale), fetchedAt = 10L, readOnly = false)
        dao.replaceChildren(other, listOf(otherRow), fetchedAt = 11L, readOnly = true)

        dao.replaceChildren(parent, listOf(fresh), fetchedAt = 20L, readOnly = true)

        assertEquals(fresh, dao.get(fresh.path))
        assertNull(dao.get(stale.path))
        assertEquals(otherRow, dao.get(otherRow.path))
        assertEquals(FolderFetchRow(parent = parent, fetchedAt = 20L, readOnly = true), dao.getFolderFetch(parent))
        assertEquals(FolderFetchRow(parent = other, fetchedAt = 11L, readOnly = true), dao.getFolderFetch(other))
        dao.observeFolderFetch(parent).test {
            assertEquals(FolderFetchRow(parent = parent, fetchedAt = 20L, readOnly = true), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
