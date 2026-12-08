package io.github.mgarmash.filex.data.migration

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.github.mgarmash.filex.data.db.newTestDatabase
import io.github.mgarmash.filex.data.secure.EncryptedSecret
import io.github.mgarmash.filex.data.secure.SecretCipher
import io.github.mgarmash.filex.data.secure.TOKEN_CIPHERTEXT_KEY
import io.github.mgarmash.filex.data.secure.TOKEN_IV_KEY
import io.github.mgarmash.filex.data.secure.TokenStore
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.model.ServerInfo
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AccountMigrationManagerTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun migratesMetadataTokenPushPinsAndCleansLegacyInputs() = runTest {
        val fixture = newFixture(backgroundScope)
        fixture.writeLegacyState()
        File(fixture.filesDir, "pins/Files/docs").mkdirs()
        File(fixture.filesDir, "pins/Files/docs/a.txt").writeText("a")

        val result = fixture.manager.migrate()

        assertEquals(AccountMigrationResult.Completed(1), result)
        val account = fixture.db.accountDao().get(LEGACY_ACCOUNT_ID)!!
        assertEquals("https://server.example/", account.serverUrl)
        assertEquals(7L, account.userId)
        assertEquals("secret-token", fixture.tokens.read(LEGACY_ACCOUNT_ID))
        assertFalse(fixture.tokens.hasLegacyToken())
        assertTrue(File(fixture.filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/docs/a.txt").isFile)
        assertFalse(File(fixture.filesDir, "pins/Files").exists())
        assertEquals("endpoint-hash", fixture.db.pushRegistrationDao().get(LEGACY_ACCOUNT_ID)?.endpointHash)
        assertTrue(fixture.settings.accountMigrationCompleted.first())
        assertTrue(fixture.settings.accountMigrationCleanupDone.first())
        assertNull(fixture.settings.serverUrl.first())
        assertNull(fixture.settings.account.first())
    }

    @Test
    fun pinMirrorConflictIsVisibleAndRetryableWithoutCompleting() = runTest {
        val fixture = newFixture(backgroundScope)
        fixture.writeLegacyState()
        File(fixture.filesDir, "pins/Files").mkdirs()
        File(fixture.filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files").mkdirs()

        val result = fixture.manager.migrate()

        assertTrue(result is AccountMigrationResult.Failure)
        assertTrue(fixture.settings.accountMigrationFailure.first()!!.contains("pin mirror migration conflict"))
        assertFalse(fixture.settings.accountMigrationCompleted.first())
        assertTrue(File(fixture.filesDir, "pins/Files").exists())
        assertTrue(File(fixture.filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files").exists())
    }

    @Test
    fun emptyInstallCompletesAndRemovesMigrationPlaceholder() = runTest {
        val fixture = newFixture(backgroundScope)

        val result = fixture.manager.migrate()

        assertEquals(AccountMigrationResult.Completed(0), result)
        assertNull(fixture.db.accountDao().get(LEGACY_ACCOUNT_ID))
    }

    private fun newFixture(scope: CoroutineScope): Fixture {
        val suffix = java.util.UUID.randomUUID().toString()
        val settingsStore = SettingsStore(dataStore(File(temporaryFolder.root, "settings-$suffix.pb"), scope))
        val secureStore = dataStore(File(temporaryFolder.root, "secure-$suffix.pb"), scope)
        val tokenStore = TokenStore(secureStore, PlainCipher)
        val db = newTestDatabase(RuntimeEnvironment.getApplication())
        val filesDir = temporaryFolder.newFolder("files-$suffix")
        val cacheDir = temporaryFolder.newFolder("cache-$suffix")
        return Fixture(
            db,
            settingsStore,
            tokenStore,
            filesDir,
            cacheDir,
            secureStore,
            AccountMigrationManager(db, settingsStore, tokenStore, filesDir, cacheDir),
        )
    }

    private suspend fun Fixture.writeLegacyState() {
        settings.setServerUrl("https://server.example")
        settings.setAccount(Account(7L, "a@example.com", "alice", "en"))
        settings.setServerInfo(ServerInfo("release", "0.62.1", 1024, 2048, null, true), 10L)
        settings.saveUnifiedPushRegistration("distributor", "endpoint-hash", 42L, 11L)
        val encrypted = PlainCipher.encrypt("secret-token".toByteArray())
        secureStore.edit {
            it[TOKEN_CIPHERTEXT_KEY] = Base64.getEncoder().encodeToString(encrypted.ciphertext)
            it[TOKEN_IV_KEY] = Base64.getEncoder().encodeToString(encrypted.iv)
        }
    }

    private fun dataStore(file: File, scope: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private class Fixture(
        val db: io.github.mgarmash.filex.data.db.FilexDatabase,
        val settings: SettingsStore,
        val tokens: TokenStore,
        val filesDir: File,
        val cacheDir: File,
        val secureStore: DataStore<Preferences>,
        val manager: AccountMigrationManager,
    ) {

    }

    companion object {
        private object PlainCipher : SecretCipher {
            override fun encrypt(plaintext: ByteArray) = EncryptedSecret(plaintext, byteArrayOf(1))
            override fun decrypt(ciphertext: ByteArray, iv: ByteArray) = ciphertext
        }

        private fun tokensDataStoreField(tokens: TokenStore): DataStore<Preferences> {
            val field = TokenStore::class.java.getDeclaredField("dataStore")
            field.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            return field.get(tokens) as DataStore<Preferences>
        }
    }
}
