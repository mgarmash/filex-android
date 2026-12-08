package io.github.mgarmash.filex.push

import android.app.Application
import android.content.Context
import androidx.room.Room
import io.github.mgarmash.filex.data.db.AccountRow
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.settings.UnifiedPushRegistration
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class UnifiedPushRoutingTest {
    private val otherAccount = AccountId("00000000-0000-4000-8000-000000000002")

    @Test
    fun messagesRouteToDefaultAndAccountInstancesAndUnknownInstancesAreIgnored() = runTest {
        val harness = Harness(testScheduler)
        harness.registry.onMessage(UnifiedPushInstances.DEFAULT_INSTANCE)
        harness.registry.onMessage("acct-${otherAccount.value}")
        harness.registry.onMessage("acct-00000000-0000-4000-8000-000000000099")
        harness.registry.onMessage("not-an-instance")
        advanceUntilIdle()

        assertEquals(mapOf(LEGACY_ACCOUNT_ID to 1, otherAccount to 1), harness.messages)
        harness.close()
    }

    @Test
    fun endpointRotationAndUnregistrationAffectOnlyTheRoutedAccount() = runTest {
        val harness = Harness(testScheduler)
        harness.storage(LEGACY_ACCOUNT_ID).registrationFlow.value = registration("https://ntfy.sh/old-legacy")
        harness.storage(otherAccount).registrationFlow.value = registration("https://ntfy.sh/old-other")
        advanceUntilIdle()

        harness.registry.onNewEndpoint(
            "acct-${otherAccount.value}",
            endpoint("https://ntfy.sh/new-other"),
        )
        advanceUntilIdle()

        assertFalse(harness.storage(LEGACY_ACCOUNT_ID).registrationFlow.value.reauthRequired)
        assertTrue(harness.storage(otherAccount).registrationFlow.value.reauthRequired)

        harness.registry.onUnregistered(UnifiedPushInstances.DEFAULT_INSTANCE)
        advanceUntilIdle()

        assertFalse(harness.storage(LEGACY_ACCOUNT_ID).registrationFlow.value.enabled)
        assertTrue(harness.storage(otherAccount).registrationFlow.value.enabled)
        harness.close()
    }

    @Test
    fun roomStorageKeepsInstancesAndRegistrationStateIndependent() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.accountDao().upsert(accountRow(LEGACY_ACCOUNT_ID, 1L))
            db.accountDao().upsert(accountRow(otherAccount, 2L))
            val legacyStorage = RoomUnifiedPushStorage({ db.pushRegistrationDao() }, LEGACY_ACCOUNT_ID)
            val otherStorage = RoomUnifiedPushStorage({ db.pushRegistrationDao() }, otherAccount)

            legacyStorage.saveRegistration("dist", "hash-legacy", 11L, 100L)
            otherStorage.saveRegistration("dist", "hash-other", 22L, 200L)
            legacyStorage.setReauthRequired(true)

            val legacy = legacyStorage.registration.first()
            val other = otherStorage.registration.first()
            assertEquals(UnifiedPushInstances.DEFAULT_INSTANCE, legacy.upInstance)
            assertEquals("acct-${otherAccount.value}", other.upInstance)
            assertTrue(legacy.reauthRequired)
            assertFalse(other.reauthRequired)
            assertEquals(11L, legacy.deviceId)
            assertEquals(22L, other.deviceId)

            legacyStorage.clearRegistration()
            assertFalse(legacyStorage.registration.first().enabled)
            assertTrue(otherStorage.registration.first().enabled)
        } finally {
            db.close()
        }
    }

    private fun endpoint(url: String) = UnifiedPushEndpointData(url, p256dh = "key", auth = "auth", temporary = false)

    private fun registration(endpoint: String) = UnifiedPushRegistration(
        enabled = true,
        distributor = "sh.ntfy.app",
        endpointHash = UnifiedPushController.sha256Hex(endpoint),
        deviceId = 7L,
        registeredAt = 1L,
    )

    private fun accountRow(accountId: AccountId, userId: Long) = AccountRow(
        id = accountId,
        serverUrl = "https://server$userId.example",
        userId = userId,
        email = "user$userId@example.com",
        username = "user$userId",
        locale = null,
        displayName = null,
        serverInfoJson = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )

    private inner class Harness(scheduler: TestCoroutineScheduler) {
        val scope = TestScope(StandardTestDispatcher(scheduler) + SupervisorJob())
        val messages = mutableMapOf<AccountId, Int>()
        private val storages = mutableMapOf<AccountId, FakeStorage>()
        private val controllers = mutableMapOf<AccountId, UnifiedPushController>()
        val registry = UnifiedPushControllerRegistry(
            accountExists = { it == LEGACY_ACCOUNT_ID || it == otherAccount },
            controllerFactory = ::controller,
            scope = scope,
        )

        fun storage(accountId: AccountId): FakeStorage =
            storages.getOrPut(accountId) { FakeStorage() }

        private fun controller(accountId: AccountId): UnifiedPushController =
            controllers.getOrPut(accountId) {
                UnifiedPushController(
                    accountId = accountId,
                    context = RuntimeEnvironment.getApplication(),
                    gateway = NoopGateway,
                    storage = storage(accountId),
                    apiProvider = { null },
                    accountProvider = { null },
                    enqueueNotificationPoll = { messages[accountId] = (messages[accountId] ?: 0) + 1 },
                    notifyReauthNeeded = {},
                    deviceLabel = { "test" },
                    scope = scope,
                )
            }

        fun close() {
            scope.cancel()
        }
    }

    private class FakeStorage : UnifiedPushStorage {
        val registrationFlow = MutableStateFlow(UnifiedPushRegistration())
        override val registration: Flow<UnifiedPushRegistration> = registrationFlow
        override suspend fun saveRegistration(distributor: String?, endpointHash: String, deviceId: Long, registeredAt: Long) {
            registrationFlow.value = UnifiedPushRegistration(true, distributor, endpointHash, deviceId, registeredAt)
        }
        override suspend fun setReauthRequired(value: Boolean) {
            registrationFlow.value = registrationFlow.value.copy(reauthRequired = value)
        }
        override suspend fun clearRegistration() {
            registrationFlow.value = UnifiedPushRegistration()
        }
    }

    private object NoopGateway : UnifiedPushGateway {
        override fun distributors(context: Context): List<String> = emptyList()
        override fun acknowledgedDistributor(context: Context): String? = null
        override fun savedDistributor(context: Context): String? = null
        override fun tryUseCurrentOrDefaultDistributor(activity: android.app.Activity, callback: (Boolean) -> Unit) = callback(false)
        override fun register(context: Context, instance: String, vapid: String) = Unit
        override fun unregister(context: Context, instance: String) = Unit
    }
}
