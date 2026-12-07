package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import io.github.mgarmash.filex.sync.SyncIssueKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinCascadeTest {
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
    fun deletingPinCascadesBaselineRowsAndSyncIssues() = runTest {
        val pinId = db.pinDao().insert(testPin("a://docs"))
        db.baselineDao().replaceAll(pinId, listOf(BaselineRow(pinId, "file", "l", "r", isDir = false)))
        db.syncIssueDao().insert(SyncIssueRow(0, pinId, "file", SyncIssueKind.FAILED, "failed", 1L))

        db.pinDao().deleteById(pinId)

        assertEquals(0L, db.baselineDao().count(pinId))
        assertEquals(0L, db.syncIssueDao().count(pinId))
    }
}
