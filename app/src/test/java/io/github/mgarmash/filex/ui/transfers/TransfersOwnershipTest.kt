package io.github.mgarmash.filex.ui.transfers

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.data.repo.TransferScheduler
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.ui.theme.FilexTheme
import io.github.mgarmash.filex.work.OpenFileBus
import io.github.mgarmash.filex.work.insertLegacyAccountPlaceholder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class TransfersOwnershipTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val first = LEGACY_ACCOUNT_ID
    private val second = AccountId("00000000-0000-4000-8000-000000000002")
    private lateinit var db: FilexDatabase
    private lateinit var scheduler: RecordingScheduler
    private lateinit var repository: TransferRepository

    @Test
    fun rowsAreLabelledByAccountAndCancelUsesRowOwnership() {
        setUpRepository()
        insertTransfer(first, TransferState.QUEUED, name = "first.bin")
        val secondRunning = insertTransfer(second, TransferState.RUNNING, name = "second.bin")

        composeTransfers()

        composeRule.waitUntilExactlyOneExists(hasText("Alpha server"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Beta server"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Alpha server").assertIsDisplayed()
        composeRule.onNodeWithText("Beta server").assertIsDisplayed()
        composeRule.onNodeWithTag("transfer-cancel-$secondRunning").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { scheduler.cancelledAccounts.isNotEmpty() }

        assertEquals(listOf(second), scheduler.cancelledAccounts)
    }

    @Test
    fun retryUsesTheFailedRowsOwningAccount() {
        setUpRepository()
        insertTransfer(first, TransferState.QUEUED, name = "first.bin")
        val secondFailed = insertTransfer(second, TransferState.FAILED, name = "second.bin")

        composeTransfers()
        composeRule.waitUntilExactlyOneExists(hasText("Beta server"), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("transfer-retry-$secondFailed").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { scheduler.enqueuedAccounts.isNotEmpty() }

        assertEquals(listOf(second), scheduler.enqueuedAccounts)
    }

    @Test
    fun clearFinishedTargetsEveryFinishedRowsOwningAccount() {
        val rows = listOf(
            transferRow(first, TransferState.DONE, "first-done.bin"),
            transferRow(first, TransferState.RUNNING, "first-active.bin"),
            transferRow(second, TransferState.FAILED, "second-failed.bin"),
            transferRow(second, TransferState.CANCELLED, "second-cancelled.bin"),
        )

        assertEquals(listOf(first, second), finishedTransferOwnerAccountIds(rows))
    }

    private fun setUpRepository() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        insertLegacyAccountPlaceholder(db)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts " +
                "(id, server_url, user_id, email, username, locale, display_name, server_info_json, server_info_fetched_at, created_at, last_used_at) " +
                "VALUES (?, 'https://beta.example', 2, 'beta@example.com', 'beta', NULL, NULL, NULL, NULL, 0, 0)",
            arrayOf(second.value),
        )
        scheduler = RecordingScheduler()
        repository = TransferRepository(context, db, SettingsStore(context), scheduler) { 1_000L }
    }

    private fun composeTransfers() {
        composeRule.setContent {
            FilexTheme {
                TransfersScreen(
                    repository = repository,
                    accountLabels = mapOf(first to "Alpha server", second to "Beta server"),
                    openFileBus = OpenFileBus(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun insertTransfer(accountId: AccountId, state: TransferState, name: String): Long = runBlocking {
        db.transferDao().insert(
            TransferRow(
                accountId = accountId,
                direction = TransferDirection.DOWN,
                remotePath = "Files://docs/$name",
                localUri = "/tmp/$name",
                displayName = name,
                size = 10L,
                bytesDone = if (state == TransferState.DONE) 10L else 0L,
                state = state,
                error = if (state == TransferState.FAILED) "failed" else null,
                createdAt = 1L,
                updatedAt = 1L,
                workId = null,
                purpose = TransferPurpose.USER,
            ),
        )
    }


    private fun transferRow(accountId: AccountId, state: TransferState, name: String) = TransferRow(
        accountId = accountId,
        direction = TransferDirection.DOWN,
        remotePath = "Files://docs/$name",
        localUri = "/tmp/$name",
        displayName = name,
        size = 10L,
        bytesDone = 0L,
        state = state,
        error = null,
        createdAt = 1L,
        updatedAt = 1L,
        workId = null,
        purpose = TransferPurpose.USER,
    )

    private class RecordingScheduler : TransferScheduler {
        val enqueuedAccounts = mutableListOf<AccountId>()
        val cancelledAccounts = mutableListOf<AccountId>()

        override fun enqueueTransfer(accountId: AccountId, id: Long, wifiOnly: Boolean): String {
            enqueuedAccounts += accountId
            return "work-$id"
        }

        override fun cancelTransfer(accountId: AccountId, id: Long) {
            cancelledAccounts += accountId
        }

        override fun enqueueCacheSweep() = Unit
    }
}
