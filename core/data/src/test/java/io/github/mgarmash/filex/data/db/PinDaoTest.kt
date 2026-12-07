package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinDaoTest {
    private lateinit var db: FilexDatabase
    private lateinit var dao: PinDao

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
        dao = db.pinDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertObserveGetAndDeletePins() = runTest {
        val firstId = dao.insert(testPin("a://one", createdAt = 2L))
        val secondId = dao.insert(testPin("a://two", kind = PinKind.FILE, createdAt = 1L))

        assertEquals("a://one", dao.get(firstId)?.remotePath)
        assertEquals("a://two", dao.getByPath("a://two")?.remotePath)
        dao.observeAll().test {
            assertEquals(listOf("a://two", "a://one"), awaitItem().map { it.remotePath })
            cancelAndIgnoreRemainingEvents()
        }

        dao.deleteById(firstId)
        assertNull(dao.get(firstId))
        assertNotNull(dao.get(secondId))
        dao.delete(requireNotNull(dao.get(secondId)))
        assertNull(dao.get(secondId))
    }

    @Test
    fun findCoveringMatchesOnlyExactSlashBoundaryOrStorageRoot() = runTest {
        dao.insert(testPin("a://"))
        dao.insert(testPin("a://x"))
        dao.insert(testPin("a://xy"))
        dao.insert(testPin("b://x"))

        assertEquals("a://x", dao.findCovering("a://x")?.remotePath)
        assertEquals("a://x", dao.findCovering("a://x/child")?.remotePath)
        assertEquals("a://xy", dao.findCovering("a://xy")?.remotePath)
        assertEquals("a://xy", dao.findCovering("a://xy/child")?.remotePath)
        assertEquals("a://", dao.findCovering("a://other")?.remotePath)
        assertEquals("a://", dao.findCovering("a://")?.remotePath)
        assertEquals("b://x", dao.findCovering("b://x/child")?.remotePath)
        assertNull(dao.findCovering("c://x"))
    }

    @Test
    fun findInsideFindsStrictDescendantsOnlyAtSlashBoundary() = runTest {
        dao.insert(testPin("a://x"))
        dao.insert(testPin("a://x/y"))
        dao.insert(testPin("a://x/y/z"))
        dao.insert(testPin("a://xy"))
        dao.insert(testPin("a://other"))
        dao.insert(testPin("b://x/y"))

        assertEquals(
            listOf("a://x/y", "a://x/y/z"),
            dao.findInside("a://x").map { it.remotePath },
        )
        assertEquals(
            listOf("a://x", "a://xy", "a://x/y", "a://x/y/z", "a://other"),
            dao.findInside("a://").map { it.remotePath },
        )
    }

    @Test
    fun updateMethodsPersistStatusProgressAndSyncFields() = runTest {
        val id = dao.insert(testPin("a://docs"))

        dao.updateStatus(id, PinStatus.SYNCING, """{"done":3,"total":9}""")
        dao.updateRunResult(id, 123L, """{"planned":9}""")
        dao.updateSyncState(id, "cursor-1", 456L, holding = true, heldCount = 7)
        dao.updateLocalBytes(id, 987L)
        dao.setHasBaseline(id, true)

        dao.get(id)!!.let { pin ->
            assertEquals(PinStatus.SYNCING, pin.status)
            assertEquals("""{"done":3,"total":9}""", pin.statusDetail)
            assertEquals(123L, pin.lastSuccessAt)
            assertEquals("""{"planned":9}""", pin.lastRunJson)
            assertEquals("cursor-1", pin.cursor)
            assertEquals(456L, pin.lastFullWalkAt)
            assertTrue(pin.holding)
            assertEquals(7, pin.heldCount)
            assertEquals(987L, pin.localBytes)
            assertTrue(pin.hasBaseline)
        }

        dao.updateHold(id, holding = false, heldCount = 0)
        dao.get(id)!!.let { pin ->
            assertFalse(pin.holding)
            assertEquals(0, pin.heldCount)
        }
    }
}
