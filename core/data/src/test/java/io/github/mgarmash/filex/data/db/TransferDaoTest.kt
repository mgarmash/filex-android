package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TransferDaoTest {
    private lateinit var db: FilexDatabase
    private lateinit var dao: TransferDao

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
        dao = db.transferDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun queueIsObservedByCreatedAtAndNextQueuedSkipsOtherStates() = runTest {
        val laterId = dao.insert(testTransfer(createdAt = 20L))
        val runningId = dao.insert(testTransfer(createdAt = 10L, state = TransferState.RUNNING))
        val firstQueuedId = dao.insert(testTransfer(createdAt = 5L))

        dao.observeQueue().test {
            assertEquals(listOf(firstQueuedId, runningId, laterId), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(firstQueuedId, dao.nextQueued()?.id)
        assertEquals(5L, dao.get(firstQueuedId)?.createdAt)
    }

    @Test
    fun progressStateWorkAndDeleteAreUpdated() = runTest {
        val id = dao.insert(testTransfer(createdAt = 1L))

        dao.updateProgress(id, bytesDone = 40L, updatedAt = 2L)
        dao.get(id)!!.let {
            assertEquals(40L, it.bytesDone)
            assertEquals(2L, it.updatedAt)
            assertEquals(TransferState.QUEUED, it.state)
        }

        dao.updateState(id, TransferState.FAILED, bytesDone = 40L, error = "io", updatedAt = 3L)
        dao.attachWork(id, "work-1", updatedAt = 4L)
        dao.get(id)!!.let {
            assertEquals(TransferState.FAILED, it.state)
            assertEquals("io", it.error)
            assertEquals("work-1", it.workId)
            assertEquals(4L, it.updatedAt)
        }

        dao.delete(id)
        assertNull(dao.get(id))
    }

    @Test
    fun terminalRowsAreNotOverwrittenByWorkerStateUpdates() = runTest {
        val id = dao.insert(testTransfer(createdAt = 1L, state = TransferState.RUNNING))
        dao.markCancelled(id, updatedAt = 2L)

        val changed = dao.updateState(id, TransferState.DONE, bytesDone = 10L, error = null, updatedAt = 3L)

        assertEquals(0, changed)
        assertEquals(TransferState.CANCELLED, dao.get(id)?.state)
    }
}
