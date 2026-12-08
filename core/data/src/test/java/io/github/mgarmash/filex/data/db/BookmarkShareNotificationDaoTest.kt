package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkShareNotificationDaoTest {
    private lateinit var db: FilexDatabase

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun uploadBookmarksRoundTripAndDelete() = runTest {
        val dao = db.uploadBookmarkDao()
        val bookmark = UploadBookmarkRow(
            key = "key-1",
            uploadId = "upload-1",
            remote = "a://file.bin",
            localPath = "/tmp/file.bin",
            size = 100L,
            mtime = 200L,
            chunkSize = 8L * 1024 * 1024,
            offset = 64L,
            hash = "sha256:abc",
            createdAt = 300L,
        )

        dao.save(bookmark)
        assertEquals(bookmark, dao.find("key-1"))
        assertEquals(1L, dao.count())

        dao.save(bookmark.copy(offset = 80L))
        assertEquals(80L, dao.find("key-1")?.offset)

        dao.delete("key-1")
        assertNull(dao.find("key-1"))
        assertEquals(0L, dao.count())
    }

    @Test
    fun sharesCanBeReplacedObservedFetchedAndDeleted() = runTest {
        val dao = db.shareDao()
        val older = ShareCacheRow(id = 2L, token = "token2", url = "https://s/2", remotePath = "a://b", hasPin = false, expiresAt = null, maxDownloads = null, downloadCount = 0, state = ShareCacheState.ACTIVE, createdAt = 20L)
        val newer = ShareCacheRow(id = 1L, token = "token1", url = "https://s/1", remotePath = "a://a", hasPin = true, expiresAt = 100L, maxDownloads = 3, downloadCount = 1, state = ShareCacheState.EXPIRED, createdAt = 10L)
        dao.upsertAll(listOf(older, newer))
        assertEquals(2L, dao.count())
        assertEquals(newer, dao.get(1L))

        dao.observeMine().test {
            assertEquals(listOf(older, newer), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        dao.replaceAll(listOf(newer.copy(state = ShareCacheState.REVOKED)))
        assertEquals(1L, dao.count())
        assertEquals(ShareCacheState.REVOKED, dao.get(1L)?.state)

        dao.delete(1L)
        assertEquals(0L, dao.count())
        dao.upsertAll(listOf(older))
        dao.deleteAll()
        assertEquals(0L, dao.count())
    }

    @Test
    fun notificationStateSavesUpdatesAndClears() = runTest {
        val dao = db.notifStateDao()
        assertNull(dao.get())

        dao.save(NotifStateRow(lastSeenId = 10L, lastPollAt = 20L))
        assertEquals(NotifStateRow(lastSeenId = 10L, lastPollAt = 20L), dao.get())

        dao.update(lastSeenId = 11L, lastPollAt = 21L)
        assertEquals(NotifStateRow(lastSeenId = 11L, lastPollAt = 21L), dao.get())

        dao.clear()
        assertNull(dao.get())
    }

    @Test
    fun shownNotificationsInsertOrIgnoreAndPruneOlderThanCutoff() = runTest {
        val dao = db.shownNotificationDao()
        assertTrue(dao.insertIfAbsent(ShownNotificationRow(id = 1L, shownAt = 100L)) >= 0L)
        assertEquals(-1L, dao.insertIfAbsent(ShownNotificationRow(id = 1L, shownAt = 200L)))
        dao.insertIfAbsent(ShownNotificationRow(id = 2L, shownAt = 300L))
        dao.insertIfAbsent(ShownNotificationRow(id = 3L, shownAt = 400L))

        assertTrue(dao.exists(1L))
        assertFalse(dao.exists(99L))
        assertEquals(3L, dao.count())

        assertEquals(1, dao.pruneOlderThan(300L))
        assertFalse(dao.exists(1L))
        assertTrue(dao.exists(2L))
        assertEquals(2L, dao.count())
    }
}
