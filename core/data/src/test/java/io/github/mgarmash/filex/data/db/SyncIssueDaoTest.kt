package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import app.cash.turbine.test
import io.github.mgarmash.filex.sync.SyncIssueKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncIssueDaoTest {
    private lateinit var db: FilexDatabase
    private lateinit var pins: PinDao
    private lateinit var dao: SyncIssueDao

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
        pins = db.pinDao()
        dao = db.syncIssueDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertLoadObserveReplaceCountAndDeleteIssues() = runTest {
        val pinId = pins.insert(testPin("a://docs"))
        val otherPinId = pins.insert(testPin("a://other"))
        val first = SyncIssueRow(id = 0, pinId = pinId, rel = "b.txt", kind = SyncIssueKind.FAILED, detail = "write failed", createdAt = 2L)
        val second = SyncIssueRow(id = 0, pinId = pinId, rel = "a.txt", kind = SyncIssueKind.CONFLICT_COPY, detail = "copy created", createdAt = 1L)
        dao.insert(first)
        dao.insertAll(listOf(second, SyncIssueRow(id = 0, pinId = otherPinId, rel = "other", kind = SyncIssueKind.MIXED, detail = "mixed", createdAt = 3L)))

        assertEquals(2L, dao.count(pinId))
        assertEquals(listOf("a.txt", "b.txt"), dao.loadForPin(pinId).map { it.rel })
        dao.observeForPin(pinId).test {
            assertEquals(listOf("a.txt", "b.txt"), awaitItem().map { it.rel })
            cancelAndIgnoreRemainingEvents()
        }

        dao.replaceForPin(pinId, listOf(SyncIssueRow(id = 0, pinId = 999L, rel = "new.txt", kind = SyncIssueKind.NAME_TOO_LONG, detail = "too long", createdAt = 4L)))
        assertEquals(listOf("new.txt"), dao.loadForPin(pinId).map { it.rel })
        assertEquals(pinId, dao.loadForPin(pinId).single().pinId)
        assertEquals(1L, dao.count(otherPinId))

        dao.deleteForPin(pinId)
        assertEquals(0L, dao.count(pinId))
    }
}
