package io.github.mgarmash.filex.data.db

import org.robolectric.RuntimeEnvironment
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BaselineDaoTest {
    private lateinit var db: FilexDatabase
    private lateinit var pins: PinDao
    private lateinit var dao: BaselineDao

    @Before
    fun setUp() {
        db = newTestDatabase(RuntimeEnvironment.getApplication())
        pins = db.pinDao()
        dao = db.baselineDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun replaceAllLoadsTwentyThousandRowsInBatchesUnderThreeSeconds() = runTest {
        val pinId = pins.insert(testPin("a://docs"))
        val rows = (1..20_000).map { index ->
            BaselineRow(
                pinId = pinId,
                rel = "dir/file-$index.txt",
                localSig = "local-$index",
                remoteSig = "remote-$index",
                isDir = false,
            )
        }

        val started = System.nanoTime()
        dao.replaceAll(pinId, rows)
        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

        assertEquals(20_000L, dao.count(pinId))
        assertEquals(rows.first(), dao.load(pinId).first())
        assertTrue("20,000-row baseline replace took ${elapsedMillis}ms", elapsedMillis < 3_000)
    }

    @Test
    fun replaceAllReplacesExistingRowsAndDeleteForPinClearsThem() = runTest {
        val pinId = pins.insert(testPin("a://docs"))
        val otherPinId = pins.insert(testPin("a://other"))
        dao.replaceAll(pinId, listOf(BaselineRow(pinId = pinId, rel = "old", localSig = "l", remoteSig = "r", isDir = false)))
        dao.replaceAll(otherPinId, listOf(BaselineRow(pinId = otherPinId, rel = "other", localSig = "l", remoteSig = "r", isDir = false)))

        dao.replaceAll(pinId, listOf(BaselineRow(pinId = pinId, rel = "new", localSig = "l2", remoteSig = "r2", isDir = true)))

        assertEquals(listOf("new"), dao.load(pinId).map { it.rel })
        assertEquals(listOf("other"), dao.load(otherPinId).map { it.rel })

        dao.deleteForPin(pinId)
        assertEquals(0L, dao.count(pinId))
        assertEquals(1L, dao.count(otherPinId))
    }

    @Test
    fun rekeyMovesRowsToNewPinWithPrefix() = runTest {
        val parentPinId = pins.insert(testPin("a://parent"))
        val childPinId = pins.insert(testPin("a://parent/child"))
        dao.replaceAll(
            childPinId,
            listOf(
                BaselineRow(pinId = childPinId, rel = "one.txt", localSig = "l1", remoteSig = "r1", isDir = false),
                BaselineRow(pinId = childPinId, rel = "dir/two.txt", localSig = "l2", remoteSig = "r2", isDir = false),
            ),
        )

        assertEquals(2, dao.rekey(childPinId, parentPinId, "child"))

        assertEquals(0L, dao.count(childPinId))
        assertEquals(
            listOf("child/dir/two.txt", "child/one.txt"),
            dao.load(parentPinId).map { it.rel },
        )
        assertTrue(dao.load(parentPinId).all { it.pinId == parentPinId })
    }
}
