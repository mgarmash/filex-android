package io.github.mgarmash.filex.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import coil3.ImageLoader
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.browse.BrowseUiState
import io.github.mgarmash.filex.ui.browse.FolderBrowseContent
import io.github.mgarmash.filex.ui.browse.FolderTopBar
import io.github.mgarmash.filex.ui.offline.OfflineContent
import io.github.mgarmash.filex.ui.offline.PinBadgeState
import io.github.mgarmash.filex.ui.offline.PinFreshness
import io.github.mgarmash.filex.ui.offline.OfflineUiState
import io.github.mgarmash.filex.ui.offline.PinListItem
import io.github.mgarmash.filex.ui.servers.ServerListItem
import io.github.mgarmash.filex.ui.servers.ServersContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FontScaleAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun folderScreenRemainsUsableAtFontScale2() {
        val entry = RemoteEntry(
            path = RemotePath.parse("Files://docs/report.pdf"),
            type = EntryType.FILE,
            size = 2_400_000L,
            lastModified = System.currentTimeMillis(),
            nodeId = 7L,
            mimeType = "application/pdf",
            thumbUrl = null,
        )

        composeRule.setContent {
            FontScale2Content {
                Column {
                    FolderTopBar(
                        path = "Files://docs",
                        sort = BrowseSort(),
                        onSortChange = {},
                        onOpenFolder = {},
                        onBack = {},
                    )
                    FolderBrowseContent(
                        state = BrowseUiState(
                            entries = listOf(entry),
                            fetchedAt = System.currentTimeMillis(),
                            loaded = true,
                        ),
                        availability = mapOf(entry.path.toString() to PinBadgeState(Availability.OFFLINE, PinFreshness.IN_SYNC, System.currentTimeMillis())),
                        serverBaseUrl = null,
                        accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
                        imageLoader = ImageLoader.Builder(RuntimeEnvironment.getApplication()).build(),
                        onRefresh = {},
                        onOpenFolder = {},
                        onOpenFile = {},
                        onShowDetails = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val rowTag = "browse-row-${entry.path}"
        composeRule.onNodeWithTag(rowTag)
            .assertIsDisplayed()
            .assertHasClickAction()
        val rowConfig = composeRule.onNodeWithTag(rowTag).fetchSemanticsNode().config
        val mergedText = rowConfig.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ")
        val mergedDescriptions = rowConfig.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        assertTrue(mergedText.contains("report.pdf"))
        assertTrue(mergedDescriptions.any { it.contains("In sync") })
        org.junit.Assert.assertEquals(Role.Button, rowConfig.getOrNull(SemanticsProperties.Role))
        assertMinHeight(rowTag)
        composeRule.onNodeWithTag("entry-details-${entry.path}")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("sort-button")
            .assertIsDisplayed()
            .assertHasClickAction()
    }


    @Test
    fun serversScreenRemainsUsableAtFontScale2() {
        val account = ServerAccount(
            id = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
            serverUrl = "https://files.example",
            userId = 1L,
            email = "user@example.com",
            username = "user",
            locale = null,
            displayName = "Work files",
            serverInfo = null,
            serverInfoFetchedAt = null,
            createdAt = 1L,
            lastUsedAt = 1L,
        )

        composeRule.setContent {
            FontScale2Content {
                ServersContent(
                    items = listOf(
                        ServerListItem(
                            account = account,
                            requiresReauth = false,
                            signingOut = false,
                            pinStatuses = listOf(PinStatus.SYNCING),
                        ),
                    ),
                    invalidAccountLink = false,
                    onOpenAccount = {},
                    onAddAccount = {},
                )
            }
        }

        composeRule.onNodeWithTag("server-row-${account.id.value}")
            .assertIsDisplayed()
            .assertHasClickAction()
        assertMinHeight("server-row-${account.id.value}")
        composeRule.onNodeWithTag("servers-add-account-action")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun offlineScreenRemainsUsableAtFontScale2() {
        val pin = PinRow(
            accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
            id = 1L,
            remotePath = "Files://docs",
            kind = PinKind.DIR,
            createdAt = 1_000L,
            status = PinStatus.HOLDING,
            heldCount = 2,
            localBytes = 2_048L,
            lastSuccessAt = System.currentTimeMillis(),
        )

        composeRule.setContent {
            FontScale2Content {
                OfflineContent(
                    state = OfflineUiState(
                        pins = listOf(PinListItem(pin, freshness = PinFreshness.STALE_ERROR)),
                        pinsBytes = pin.localBytes,
                        cacheBytes = 1_024L,
                    ),
                    accountLabels = mapOf(pin.accountId to "Test server"),
                    onSyncAll = {},
                    onClearCache = {},
                    onOpenPin = { _, _ -> },
                    onSyncNow = {},
                    onOpenFolder = { _, _, _ -> },
                    onRemove = {},
                    onEnableOffline = {},
                    onDisableOffline = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithTag("offline-summary").assertIsDisplayed()
        composeRule.onNodeWithText("Sync all").assertIsDisplayed()
        composeRule.onNodeWithTag("pin-row-1")
            .assertIsDisplayed()
            .assertHasClickAction()
        val pinConfig = composeRule.onNodeWithTag("pin-row-1").fetchSemanticsNode().config
        val pinText = pinConfig.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ")
        assertTrue(pinText.contains("Files://docs"))
        assertTrue(pinText.contains("Stale / error"))
        org.junit.Assert.assertEquals(Role.Button, pinConfig.getOrNull(SemanticsProperties.Role))
        assertMinHeight("pin-row-1")
        composeRule.onNodeWithTag("pin-sync-1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("pin-open-1", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("pin-remove-1", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    private fun assertMinHeight(tag: String) {
        val bounds = composeRule.onNodeWithTag(tag).getBoundsInRoot()
        assertTrue((bounds.bottom - bounds.top).value >= 48f)
    }
}
