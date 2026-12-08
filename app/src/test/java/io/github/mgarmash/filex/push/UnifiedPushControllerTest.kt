package io.github.mgarmash.filex.push

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import io.github.mgarmash.filex.api.PushEndpointRefusedException
import io.github.mgarmash.filex.api.PushStatus
import io.github.mgarmash.filex.api.TotpRequiredException
import io.github.mgarmash.filex.data.settings.UnifiedPushRegistration
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class UnifiedPushControllerTest {
    private lateinit var context: Context
    private lateinit var activity: ComponentActivity

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
    }

    @Test
    fun noDistributorEndsInErrorWithoutEnabling() = runTest {
        val harness = Harness(testScheduler, distributors = emptyList())

        harness.controller.enable(activity)
        advanceUntilIdle()

        assertEquals(UnifiedPushPhase.ERROR, harness.controller.state.value.phase)
        assertEquals(UnifiedPushError.NoDistributor, harness.controller.state.value.error)
        assertFalse(harness.storage.registrationFlow.value.enabled)
        harness.close()
    }

    @Test
    fun totpRequiredReturnsToCredentialsAndShowsTotpField() = runTest {
        val harness = Harness(testScheduler)
        harness.api.loginException = TotpRequiredException(400, "totp_required", "totp required", "{}")
        harness.controller.enable(activity)
        advanceUntilIdle()

        harness.controller.submitCredentials("password", null)
        advanceUntilIdle()

        assertEquals(UnifiedPushPhase.CREDENTIALS_REQUIRED, harness.controller.state.value.phase)
        assertTrue(harness.controller.state.value.totpRequired)
        assertEquals(UnifiedPushError.TotpRequired, harness.controller.state.value.error)
        assertFalse(harness.storage.registrationFlow.value.enabled)
        harness.close()
    }

    @Test
    fun refusedEndpointReportsHostAndDoesNotStoreRegistration() = runTest {
        val harness = Harness(testScheduler)
        harness.api.subscribeException = PushEndpointRefusedException(400, "push_endpoint_refused", "refused", "{}")
        harness.controller.enable(activity)
        advanceUntilIdle()
        harness.controller.submitCredentials("password", null)
        advanceUntilIdle()

        harness.controller.onNewEndpoint(endpoint())
        advanceUntilIdle()

        val error = harness.controller.state.value.error
        assertTrue(error is UnifiedPushError.EndpointRefused)
        assertEquals("ntfy.sh", (error as UnifiedPushError.EndpointRefused).host)
        assertFalse(harness.storage.registrationFlow.value.enabled)
        assertEquals(1, harness.api.subscribeCalls.size)
        harness.close()
    }

    @Test
    fun successStoresDistributorEndpointHashDeviceIdAndDate() = runTest {
        val harness = Harness(testScheduler)
        harness.controller.enable(activity)
        advanceUntilIdle()
        assertEquals(UnifiedPushPhase.CREDENTIALS_REQUIRED, harness.controller.state.value.phase)
        assertEquals("user@example.com", harness.controller.state.value.login)

        harness.controller.submitCredentials("password", null)
        advanceUntilIdle()
        assertEquals(UnifiedPushPhase.WAITING_FOR_ENDPOINT, harness.controller.state.value.phase)
        assertEquals(FakePushSessionApi.VAPID, harness.gateway.registeredVapid)
        assertEquals(UnifiedPushInstances.DEFAULT_INSTANCE, harness.gateway.registeredInstance)

        harness.controller.onNewEndpoint(endpoint())
        advanceUntilIdle()

        val registration = harness.storage.registrationFlow.value
        assertTrue(registration.enabled)
        assertEquals(FakeUnifiedPushGateway.DISTRIBUTOR, registration.distributor)
        assertEquals(UnifiedPushController.sha256Hex(endpoint().url), registration.endpointHash)
        assertEquals(42L, registration.deviceId)
        assertEquals(1_700_000_000_000L, registration.registeredAt)
        assertFalse(registration.reauthRequired)
        assertEquals(UnifiedPushPhase.IDLE, harness.controller.state.value.phase)
        assertEquals("session-token", harness.api.subscribeCalls.single().session)
        assertEquals("filex Android · test device", harness.api.subscribeCalls.single().label)
        harness.close()
    }

    @Test
    fun nonLegacyAccountRegistersDedicatedConnectorInstance() = runTest {
        val accountId = AccountId("00000000-0000-4000-8000-000000000002")
        val harness = Harness(testScheduler, accountId = accountId)
        harness.controller.enable(activity)
        advanceUntilIdle()
        harness.controller.submitCredentials("password", null)
        advanceUntilIdle()

        assertEquals("acct-${accountId.value}", harness.gateway.registeredInstance)
        harness.close()
    }

    @Test
    fun cancelWhileSubscribeIsInFlightDoesNotStoreRegistration() = runTest {
        val harness = Harness(testScheduler)
        val gate = CompletableDeferred<Unit>()
        harness.api.subscribeGate = gate
        harness.controller.enable(activity)
        advanceUntilIdle()
        harness.controller.submitCredentials("password", null)
        advanceUntilIdle()

        harness.controller.onNewEndpoint(endpoint())
        advanceUntilIdle()
        assertEquals(UnifiedPushPhase.SUBSCRIBING, harness.controller.state.value.phase)
        assertEquals(1, harness.api.subscribeCalls.size)

        harness.controller.cancelEnable()
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(harness.storage.registrationFlow.value.enabled)
        assertEquals(UnifiedPushPhase.IDLE, harness.controller.state.value.phase)
        harness.close()
    }

    @Test
    fun rotatedEndpointMarksReauthAndPostsNotification() = runTest {
        val harness = Harness(testScheduler)
        harness.storage.registrationFlow.value = UnifiedPushRegistration(
            enabled = true,
            distributor = FakeUnifiedPushGateway.DISTRIBUTOR,
            endpointHash = UnifiedPushController.sha256Hex("https://ntfy.sh/old-endpoint"),
            deviceId = 41L,
            registeredAt = 1L,
        )
        advanceUntilIdle()

        harness.controller.onNewEndpoint(endpoint(url = "https://ntfy.sh/new-endpoint"))
        advanceUntilIdle()

        assertTrue(harness.storage.registrationFlow.value.reauthRequired)
        assertEquals(1, harness.reauthNotifications)
        harness.close()
    }

    @Test
    fun repeatedCurrentEndpointDoesNotAskForReauth() = runTest {
        val harness = Harness(testScheduler)
        harness.storage.registrationFlow.value = UnifiedPushRegistration(
            enabled = true,
            distributor = FakeUnifiedPushGateway.DISTRIBUTOR,
            endpointHash = UnifiedPushController.sha256Hex(endpoint().url),
            deviceId = 41L,
            registeredAt = 1L,
        )
        advanceUntilIdle()

        harness.controller.onNewEndpoint(endpoint())
        advanceUntilIdle()

        assertFalse(harness.storage.registrationFlow.value.reauthRequired)
        assertEquals(0, harness.reauthNotifications)
        harness.close()
    }

    @Test
    fun disableUnregistersAndClearsRegistration() = runTest {
        val harness = Harness(testScheduler)
        harness.storage.registrationFlow.value = UnifiedPushRegistration(
            enabled = true,
            distributor = FakeUnifiedPushGateway.DISTRIBUTOR,
            endpointHash = UnifiedPushController.sha256Hex(endpoint().url),
            deviceId = 41L,
            registeredAt = 1L,
        )
        advanceUntilIdle()

        harness.controller.disable()
        advanceUntilIdle()

        assertEquals(1, harness.gateway.unregisterCalls)
        assertEquals(listOf(UnifiedPushInstances.DEFAULT_INSTANCE), harness.gateway.unregisteredInstances)
        assertFalse(harness.storage.registrationFlow.value.enabled)
        assertEquals(UnifiedPushPhase.IDLE, harness.controller.state.value.phase)
        harness.close()
    }

    @Test
    fun onMessageEnqueuesExpeditedNotificationPoll() = runTest {
        val harness = Harness(testScheduler)

        harness.controller.onMessage()

        assertEquals(1, harness.notificationPollEnqueues)
        harness.close()
    }

    private fun endpoint(
        url: String = "https://ntfy.sh/up/filex-token",
    ) = UnifiedPushEndpointData(
        url = url,
        p256dh = "p256dh-key",
        auth = "auth-secret",
        temporary = false,
    )

    private inner class Harness(
        scheduler: TestCoroutineScheduler,
        distributors: List<String> = listOf(FakeUnifiedPushGateway.DISTRIBUTOR),
        accountId: AccountId = LEGACY_ACCOUNT_ID,
    ) {
        val gateway = FakeUnifiedPushGateway(distributors)
        val storage = FakeUnifiedPushStorage()
        val api = FakePushSessionApi()
        var notificationPollEnqueues = 0
        var reauthNotifications = 0
        val scope: TestScope = TestScope(StandardTestDispatcher(scheduler) + SupervisorJob())
        val controller = UnifiedPushController(
            accountId = accountId,
            context = context,
            gateway = gateway,
            storage = storage,
            apiProvider = { api },
            accountProvider = { Account(userId = 1L, email = "user@example.com", username = "user", locale = null) },
            enqueueNotificationPoll = { notificationPollEnqueues++ },
            notifyReauthNeeded = { reauthNotifications++ },
            deviceLabel = { "filex Android · test device" },
            scope = scope,
            nowMillis = { 1_700_000_000_000L },
        )

        fun close() {
            scope.cancel()
        }
    }

    private class FakeUnifiedPushGateway(
        private val availableDistributors: List<String>,
    ) : UnifiedPushGateway {
        var registeredInstance: String? = null
        var registeredVapid: String? = null
        var unregisterCalls = 0
        val unregisteredInstances = mutableListOf<String>()

        override fun distributors(context: Context): List<String> = availableDistributors

        override fun acknowledgedDistributor(context: Context): String = DISTRIBUTOR

        override fun savedDistributor(context: Context): String = DISTRIBUTOR

        override fun tryUseCurrentOrDefaultDistributor(activity: android.app.Activity, callback: (Boolean) -> Unit) {
            callback(true)
        }

        override fun register(context: Context, instance: String, vapid: String) {
            registeredInstance = instance
            registeredVapid = vapid
        }

        override fun unregister(context: Context, instance: String) {
            unregisteredInstances += instance
            unregisterCalls++
        }

        companion object {
            const val DISTRIBUTOR = "sh.ntfy.app"
        }
    }

    private class FakeUnifiedPushStorage : UnifiedPushStorage {
        val registrationFlow = MutableStateFlow(UnifiedPushRegistration())
        override val registration: Flow<UnifiedPushRegistration> = registrationFlow

        override suspend fun saveRegistration(distributor: String?, endpointHash: String, deviceId: Long, registeredAt: Long) {
            registrationFlow.value = UnifiedPushRegistration(
                enabled = true,
                distributor = distributor,
                endpointHash = endpointHash,
                deviceId = deviceId,
                registeredAt = registeredAt,
                reauthRequired = false,
            )
        }

        override suspend fun setReauthRequired(value: Boolean) {
            registrationFlow.value = registrationFlow.value.copy(reauthRequired = value)
        }

        override suspend fun clearRegistration() {
            registrationFlow.value = UnifiedPushRegistration()
        }
    }

    private class FakePushSessionApi : PushSessionApi {
        data class SubscribeCall(
            val session: String,
            val endpoint: String,
            val p256dh: String,
            val auth: String,
            val label: String,
        )

        var loginException: Exception? = null
        var subscribeException: Exception? = null
        var subscribeGate: CompletableDeferred<Unit>? = null
        val subscribeCalls = mutableListOf<SubscribeCall>()

        override suspend fun passwordLogin(login: String, password: String, totp: String?): String {
            loginException?.let { throw it }
            return "session-token"
        }

        override suspend fun pushStatus(session: String): PushStatus = PushStatus(
            available = true,
            reason = null,
            publicKey = VAPID,
            devices = emptyList(),
        )

        override suspend fun pushSubscribe(
            session: String,
            endpoint: String,
            p256dh: String,
            auth: String,
            label: String,
        ): Long {
            subscribeCalls += SubscribeCall(session, endpoint, p256dh, auth, label)
            subscribeException?.let { throw it }
            subscribeGate?.await()
            return 42L
        }

        companion object {
            val VAPID: String = "A".repeat(87)
        }
    }
}
