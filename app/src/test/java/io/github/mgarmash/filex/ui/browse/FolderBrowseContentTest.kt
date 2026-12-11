package io.github.mgarmash.filex.ui.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import coil3.ImageLoader
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.ui.offline.PinBadgeState
import io.github.mgarmash.filex.ui.offline.PinFreshness
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FolderBrowseContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun listRendersRowsAndSortChangeReordersThem() {
        val entries = listOf(
            entry("zeta.txt", size = 10L, modified = 300L),
            entry("alpha.txt", size = 20L, modified = 100L),
            entry("middle.txt", size = 30L, modified = 200L),
        )

        composeRule.setContent {
            FilexTheme {
                var sort by remember { mutableStateOf(BrowseSort()) }
                Column {
                    FolderTopBar(
                        path = "Files://docs",
                        sort = sort,
                        onSortChange = { sort = it },
                        onOpenFolder = {},
                        onBack = {},
                    )
                    FolderBrowseContent(
                        state = BrowseUiState(
                            entries = entries,
                            fetchedAt = 1_000L,
                            sort = sort,
                            loaded = true,
                        ),
                        serverBaseUrl = null,
                        accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
                        imageLoader = ImageLoader.Builder(RuntimeEnvironment.getApplication()).build(),
                        onRefresh = {},
                        onOpenFolder = {},
                        onOpenFile = {},
                        onShowDetails = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("alpha.txt").assertIsDisplayed()
        composeRule.onNodeWithText("middle.txt").assertIsDisplayed()
        composeRule.onNodeWithText("zeta.txt").assertIsDisplayed()
        val alphaBefore = topOf("Files://docs/alpha.txt")
        val zetaBefore = topOf("Files://docs/zeta.txt")
        assertTrue(alphaBefore < zetaBefore)

        composeRule.onNodeWithTag("sort-button").performClick()
        composeRule.onNodeWithTag("sort-modified-descending").performClick()
        composeRule.waitForIdle()

        val alphaAfter = topOf("Files://docs/alpha.txt")
        val zetaAfter = topOf("Files://docs/zeta.txt")
        assertTrue(zetaAfter < alphaAfter)
    }

    @Test
    fun fileTapOpensAndLongPressOrOverflowShowsDetails() {
        val file = entry("report.pdf", size = 10L, modified = 300L)
        var opened: RemoteEntry? = null
        var details: RemoteEntry? = null

        composeRule.setContent {
            FilexTheme {
                FolderBrowseContent(
                    state = BrowseUiState(
                        entries = listOf(file),
                        fetchedAt = 1_000L,
                        loaded = true,
                    ),
                    serverBaseUrl = null,
                    accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
                    imageLoader = ImageLoader.Builder(RuntimeEnvironment.getApplication()).build(),
                    onRefresh = {},
                    onOpenFolder = {},
                    onOpenFile = { opened = it },
                    onShowDetails = { details = it },
                )
            }
        }

        val row = composeRule.onNodeWithTag("browse-row-${file.path}")
        row.performClick()
        composeRule.waitForIdle()
        assertEquals(file, opened)
        assertNull(details)

        row.performTouchInput {
            down(center)
            advanceEventTime(1_000)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(file, details)

        details = null
        composeRule.onNodeWithTag("entry-details-${file.path}").performClick()
        composeRule.waitForIdle()
        assertEquals(file, details)
    }

    @Test
    fun favoriteStarTogglesWithoutOpeningTheRow() {
        val file = entry("favorite-me.txt", size = 10L, modified = 300L)
        var toggled: RemoteEntry? = null
        var opened: RemoteEntry? = null

        composeRule.setContent {
            FilexTheme {
                var favorite by remember { mutableStateOf(false) }
                FolderBrowseContent(
                    state = BrowseUiState(
                        entries = listOf(file),
                        fetchedAt = 1_000L,
                        loaded = true,
                    ),
                    serverBaseUrl = null,
                    accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
                    imageLoader = ImageLoader.Builder(RuntimeEnvironment.getApplication()).build(),
                    onRefresh = {},
                    onOpenFolder = {},
                    onOpenFile = { opened = it },
                    onShowDetails = {},
                    onToggleFavorite = {
                        toggled = it
                        favorite = !favorite
                    },
                    availability = mapOf(
                        file.path.toString() to PinBadgeState(
                            availability = Availability.ONLINE,
                            favorite = favorite,
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithContentDescription("Add to favorites", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite-toggle-${file.path}", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        assertEquals(file, toggled)
        assertNull(opened)
        composeRule.onNodeWithContentDescription("Remove from favorites", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun pinBadgeSyncActionUsesTheCoveringPin() {
        val entry = entry("pinned.txt", size = 10L, modified = 100L)
        var syncedPinId = -1L

        composeRule.setContent {
            FilexTheme {
                FolderBrowseContent(
                    state = BrowseUiState(
                        entries = listOf(entry),
                        fetchedAt = 1_000L,
                        loaded = true,
                    ),
                    serverBaseUrl = null,
                    accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
                    imageLoader = ImageLoader.Builder(RuntimeEnvironment.getApplication()).build(),
                    onRefresh = {},
                    onOpenFolder = {},
                    onOpenFile = {},
                    onShowDetails = {},
                    availability = mapOf(
                        entry.path.toString() to PinBadgeState(
                            availability = Availability.OFFLINE,
                            freshness = PinFreshness.STALE_ERROR,
                            lastSuccessAt = 1_000L,
                            pinId = 42L,
                        ),
                    ),
                    onSyncPin = { syncedPinId = it },
                )
            }
        }

        composeRule.onNodeWithTag("pin-badge-sync-${entry.path}", useUnmergedTree = true).performClick()

        assertEquals(42L, syncedPinId)
    }

    private fun entry(name: String, size: Long, modified: Long): RemoteEntry = RemoteEntry(
        path = RemotePath.parse("Files://docs/$name"),
        type = EntryType.FILE,
        size = size,
        lastModified = modified,
        nodeId = 0L,
        mimeType = "text/plain",
        thumbUrl = null,
    )

    private fun topOf(path: String): Float =
        composeRule.onNodeWithTag("browse-row-$path").getBoundsInRoot().top.value
}
