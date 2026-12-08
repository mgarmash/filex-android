package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ServerConnectionFactoryTest {
    private lateinit var server: MockWebServer
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp(): Unit = runBlocking {
        server = MockWebServer()
        server.start()
        settingsStore = SettingsStore(RuntimeEnvironment.getApplication())
        settingsStore.clear()
        settingsStore.setServerUrl(server.url("/").toString())
    }

    @After
    fun tearDown(): Unit = runBlocking {
        settingsStore.clear()
        server.shutdown()
    }

    @Test
    fun releaseBuildDoesNotLogEvenWhenDiagnosticsSettingIsEnabled() = runTest {
        settingsStore.setDiagnosticsHttpLogging(true)
        val messages = mutableListOf<String>()
        val factory = newFactory(debugBuild = false, logger = messages::add)

        server.enqueue(healthResponse())
        check(factory.current()!!.api.health())

        assertTrue(messages.isEmpty())
    }

    @Test
    fun diagnosticsLoggingFollowsTheSettingAndRedactsCredentials() = runTest {
        val messages = mutableListOf<String>()
        val factory = newFactory(debugBuild = true, logger = messages::add)

        server.enqueue(healthResponse())
        check(factory.current()!!.api.health())
        assertTrue(messages.isEmpty())

        settingsStore.setDiagnosticsHttpLogging(true)
        server.enqueue(healthResponse())
        check(factory.current()!!.api.health())

        assertTrue(messages.isNotEmpty())
        assertTrue(messages.none { it.contains(SECRET_TOKEN) })
    }

    private fun newFactory(
        debugBuild: Boolean,
        logger: (String) -> Unit,
    ): ServerConnectionFactory = ServerConnectionFactory(
        settingsStore = settingsStore,
        tokenProvider = { SECRET_TOKEN },
        okHttp = OkHttpClient(),
        userAgent = "filex-android/test (Android test)",
        debugBuild = debugBuild,
        logger = logger,
    )

    private fun healthResponse(): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody("""{"status":"ok"}""")

    private companion object {
        const val SECRET_TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    }
}
