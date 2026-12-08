package io.github.mgarmash.filex.work

import androidx.room.Room
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.secure.SecretCipher
import io.github.mgarmash.filex.data.secure.TokenStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ServerConnectionFactoryTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun connectionsAreCachedPerAccountAndIsolated() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = testDb(context)
        val other = AccountId("22222222-2222-4222-8222-222222222222")
        db.accountDao().upsert(accountRow(other, server.url("/").toString(), userId = 2L))
        db.accountDao().upsert(accountRow(LEGACY_ACCOUNT_ID, server.url("/").toString()))
        val settings = SettingsStore(context)
        val tokens = tokenStore(context)
        tokens.save(LEGACY_ACCOUNT_ID, "token-a")
        tokens.save(other, "token-b")
        val provider = newProvider(db.accountDao(), tokens, settings, debugBuild = true, messages = mutableListOf())

        val first = provider.connection(LEGACY_ACCOUNT_ID)!!
        val same = provider.connection(LEGACY_ACCOUNT_ID)!!
        val second = provider.connection(other)!!

        assertSame(first, same)
        assertNotSame(first, second)
        assertTrue(first.api != second.api)

        server.enqueue(healthResponse())
        server.enqueue(healthResponse())
        check(first.api.health())
        check(second.api.health())
        assertEquals("Bearer token-a", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer token-b", server.takeRequest().getHeader("Authorization"))

        settings.setActiveAccount(other)
        assertSame(first, provider.connection(LEGACY_ACCOUNT_ID)!!)
        assertSame(second, provider.connection(other)!!)
        db.close()
    }

    @Test
    fun unauthorizedResponsesAreAttributedToTheOwningConnectionAccount() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = testDb(context)
        val other = AccountId("22222222-2222-4222-8222-222222222222")
        db.accountDao().upsert(accountRow(LEGACY_ACCOUNT_ID, server.url("/").toString()))
        db.accountDao().upsert(accountRow(other, server.url("/").toString(), userId = 2L))
        val tokens = tokenStore(context)
        tokens.save(LEGACY_ACCOUNT_ID, "token-a")
        tokens.save(other, "token-b")
        val unauthorized = mutableListOf<AccountId>()
        val provider = AccountConnectionProvider(
            accountDaoProvider = { db.accountDao() },
            tokenStore = tokens,
            settingsStore = SettingsStore(context),
            okHttp = OkHttpClient(),
            userAgent = "filex-android/test",
            debugBuild = false,
            onUnauthorized = { unauthorized += it },
        )

        repeat(2) { server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}""")) }
        runCatching { provider.connection(LEGACY_ACCOUNT_ID)!!.api.health() }
        runCatching { provider.connection(other)!!.api.health() }

        assertEquals(listOf(LEGACY_ACCOUNT_ID, other), unauthorized)
        db.close()
    }

    @Test
    fun diagnosticsLoggingFollowsTheSettingAndRedactsCredentials() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = testDb(context)
        db.accountDao().upsert(accountRow(LEGACY_ACCOUNT_ID, server.url("/").toString()))
        val settings = SettingsStore(context)
        settings.setDiagnosticsHttpLogging(true)
        val tokens = tokenStore(context)
        tokens.save(LEGACY_ACCOUNT_ID, SECRET_TOKEN)
        val messages = mutableListOf<String>()
        val provider = newProvider(db.accountDao(), tokens, settings, debugBuild = true, messages = messages)

        server.enqueue(healthResponse())
        check(provider.connection(LEGACY_ACCOUNT_ID)!!.api.health())

        assertTrue(messages.isNotEmpty())
        assertTrue(messages.none { it.contains(SECRET_TOKEN) })
        db.close()
    }

    @Test
    fun missingOrUnknownAccountHasNoConnection() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val db = testDb(context)
        val provider = newProvider(db.accountDao(), tokenStore(context), SettingsStore(context), debugBuild = false, messages = mutableListOf())
        assertNull(provider.connection(LEGACY_ACCOUNT_ID))
        db.close()
    }

    private fun newProvider(
        accountDao: io.github.mgarmash.filex.data.db.AccountDao,
        tokens: TokenStore,
        settings: SettingsStore,
        debugBuild: Boolean,
        messages: MutableList<String>,
    ) = AccountConnectionProvider(
        accountDaoProvider = { accountDao },
        tokenStore = tokens,
        settingsStore = settings,
        okHttp = OkHttpClient(),
        userAgent = "filex-android/test",
        debugBuild = debugBuild,
        onUnauthorized = {},
        logger = messages::add,
    )

    private fun tokenStore(context: android.content.Context): TokenStore {
        val cipher = object : SecretCipher {
            override fun encrypt(plaintext: ByteArray) = io.github.mgarmash.filex.data.secure.EncryptedSecret(plaintext, byteArrayOf(1))
            override fun decrypt(ciphertext: ByteArray, iv: ByteArray): ByteArray = ciphertext
        }
        return TokenStore(context, cipherFactory = { cipher }, legacyCipher = cipher)
    }

    private fun testDb(context: android.content.Context): FilexDatabase =
        Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java).allowMainThreadQueries().build()

    private fun accountRow(accountId: AccountId, url: String, userId: Long = 1L) = io.github.mgarmash.filex.data.db.AccountRow(
        id = accountId,
        serverUrl = url,
        userId = userId,
        email = "a@example.com",
        username = "a",
        locale = null,
        displayName = null,
        serverInfoJson = null,
        serverInfoFetchedAt = null,
        createdAt = 1,
        lastUsedAt = 1,
    )

    private fun healthResponse(): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody("""{"status":"ok"}""")

    private companion object {
        const val SECRET_TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    }
}
