package io.github.mgarmash.filex.ui.offline

import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.settings.SyncInterval
import org.junit.Assert.assertEquals
import org.junit.Test

class PinFreshnessTest {
    private val now = 1_700_000_000_000L

    @Test
    fun recentSuccessfulSyncIsInSync() {
        val pin = pin(status = PinStatus.IDLE, lastSuccessAt = now - 59L * 60L * 1000L)

        assertEquals(PinFreshness.IN_SYNC, classifyPinFreshness(pin, SyncInterval.H1, now))
    }

    @Test
    fun successfulSyncOlderThanTheIntervalIsStale() {
        val pin = pin(status = PinStatus.IDLE, lastSuccessAt = now - 61L * 60L * 1000L)

        assertEquals(PinFreshness.STALE_ERROR, classifyPinFreshness(pin, SyncInterval.H1, now))
    }

    @Test
    fun manualIntervalDoesNotExpireASuccessfulSync() {
        val pin = pin(status = PinStatus.IDLE, lastSuccessAt = now - 30L * 24L * 60L * 60L * 1000L)

        assertEquals(PinFreshness.IN_SYNC, classifyPinFreshness(pin, SyncInterval.MANUAL, now))
    }

    @Test
    fun failureStatesAreNeverFreshEvenWhenAPreviousSyncSucceeded() {
        for (status in listOf(
            PinStatus.ERROR,
            PinStatus.REMOTE_MISSING,
            PinStatus.LOCAL_MISSING,
            PinStatus.HOLDING,
            PinStatus.AUTH_REQUIRED,
        )) {
            val pin = pin(status = status, lastSuccessAt = now)

            assertEquals(status.name, PinFreshness.STALE_ERROR, classifyPinFreshness(pin, SyncInterval.H1, now))
        }
    }

    @Test
    fun queuedAndSyncingPinsAreDistinctActivityStates() {
        assertEquals(PinFreshness.QUEUED, classifyPinFreshness(pin(status = PinStatus.QUEUED), SyncInterval.H1, now))
        assertEquals(PinFreshness.SYNCING, classifyPinFreshness(pin(status = PinStatus.SYNCING), SyncInterval.H1, now))
    }

    @Test
    fun idlePinWithoutASuccessfulSyncIsUnknown() {
        assertEquals(PinFreshness.OFFLINE_UNKNOWN, classifyPinFreshness(pin(status = PinStatus.IDLE), SyncInterval.H1, now))
    }

    @Test
    fun unavailableNetworkOnlyMakesFreshPinsUnknown() {
        assertEquals(
            PinFreshness.OFFLINE_UNKNOWN,
            freshnessWithNetwork(PinFreshness.IN_SYNC, networkAvailable = false),
        )
        assertEquals(
            PinFreshness.STALE_ERROR,
            freshnessWithNetwork(PinFreshness.STALE_ERROR, networkAvailable = false),
        )
    }

    @Test
    fun decodesPersistedLastRunSummary() {
        val summary = decodePinRunSummary(
            """{"planned":3,"applied":2,"uploaded":1,"downloaded":1,"removedHere":0,"removedServer":0,"conflicts":1,"identical":4,"held":0,"failed":0,"durationMs":125,"status":"SUCCESS"}""",
        )

        assertEquals(3, summary?.planned)
        assertEquals(1, summary?.downloaded)
        assertEquals(125L, summary?.durationMs)
        assertEquals("SUCCESS", summary?.status)
    }

    private fun pin(status: PinStatus, lastSuccessAt: Long? = null) = PinRow(
        accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
        id = 1L,
        remotePath = "Files://docs",
        kind = PinKind.DIR,
        createdAt = 1L,
        status = status,
        lastSuccessAt = lastSuccessAt,
    )
}
