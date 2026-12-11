package io.github.mgarmash.filex.ui.offline

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineOwnershipTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val first = AccountId("00000000-0000-4000-8000-000000000001")
    private val second = AccountId("00000000-0000-4000-8000-000000000002")

    @Test
    fun pinsAreGroupedByAccountAndStarUsesTheRowsOwningAccount() {
        val firstPin = pin(id = 11L, accountId = first, path = "Files://same-name")
        val secondPin = pin(id = 22L, accountId = second, path = "Files://same-name")
        var removedPin: PinRow? = null

        composeRule.setContent {
            FilexTheme {
                OfflineContent(
                    state = OfflineUiState(
                        pins = listOf(
                            PinListItem(firstPin, freshness = PinFreshness.IN_SYNC),
                            PinListItem(secondPin, freshness = PinFreshness.IN_SYNC),
                        ),
                    ),
                    accountLabels = mapOf(first to "Alpha server", second to "Beta server"),
                    onOpenFavorite = {},
                    onRemove = { removedPin = it },
                    onEnableOffline = {},
                    onDisableOffline = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithTag("offline-account-header-${first.value}").assertIsDisplayed()
        composeRule.onNodeWithTag("offline-list")
            .performScrollToNode(hasTestTag("pin-row-${secondPin.id}"))
        composeRule.onNodeWithTag("offline-account-header-${second.value}").assertIsDisplayed()
        composeRule.onNodeWithTag("pin-favorite-toggle-${secondPin.id}", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()

        assertEquals(secondPin, removedPin)
        assertEquals(second, removedPin?.accountId)
        composeRule.onNodeWithTag("pin-sync-${secondPin.id}", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("pin-open-${secondPin.id}", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("pin-remove-${secondPin.id}", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("offline-summary").assertDoesNotExist()
    }

    @Test
    fun plainFavoriteShowsHollowOfflineToggleAndNoOfflineState() {
        val plain = pin(id = 33L, accountId = first, path = "Files://bookmarked").copy(
            offlineEnabled = false,
            status = PinStatus.ERROR,
            localBytes = 99L,
        )
        var enablePin: PinRow? = null

        composeRule.setContent {
            FilexTheme {
                OfflineContent(
                    state = OfflineUiState(
                        pins = listOf(PinListItem(plain, freshness = PinFreshness.STALE_ERROR)),
                    ),
                    accountLabels = mapOf(first to "Alpha server"),
                    onOpenFavorite = {},
                    onRemove = {},
                    onEnableOffline = { enablePin = it },
                    onDisableOffline = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithText("Bookmark only — not offline").assertDoesNotExist()
        composeRule.onNodeWithText("Stale / error").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Enable offline sync", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()

        assertEquals(plain, enablePin)
    }

    @Test
    fun inheritedOfflineFavoriteShowsDisabledOfflineState() {
        val parent = pin(id = 40L, accountId = first, path = "Files://parent")
        val child = pin(id = 41L, accountId = first, path = "Files://parent/child").copy(offlineEnabled = false)
        var enabledPin: PinRow? = null

        composeRule.setContent {
            FilexTheme {
                OfflineContent(
                    state = OfflineUiState(
                        pins = listOf(PinListItem(child, coveringPin = parent)),
                    ),
                    accountLabels = mapOf(first to "Alpha server"),
                    onOpenFavorite = {},
                    onRemove = {},
                    onEnableOffline = { enabledPin = it },
                    onDisableOffline = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithContentDescription(
            "Available offline through Files://parent",
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("pin-offline-toggle-${child.id}", useUnmergedTree = true)
            .assertIsNotEnabled()

        assertEquals(null, enabledPin)
    }

    @Test
    fun rowClickRequestsFavoriteNavigation() {
        val favorite = pin(id = 44L, accountId = first, path = "Files://docs/report.pdf").copy(kind = PinKind.FILE)
        var opened: PinRow? = null

        composeRule.setContent {
            FilexTheme {
                OfflineContent(
                    state = OfflineUiState(pins = listOf(PinListItem(favorite))),
                    accountLabels = mapOf(first to "Alpha server"),
                    onOpenFavorite = { opened = it },
                    onRemove = {},
                    onEnableOffline = {},
                    onDisableOffline = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithText("report.pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("pin-row-${favorite.id}").performClick()

        assertEquals(favorite, opened)
    }

    @Test
    fun syncAllLivesInTheTopBarOverflow() {
        var syncAll = false

        composeRule.setContent {
            FilexTheme {
                FavoritesTopBar(
                    syncAllEnabled = true,
                    onSyncAll = { syncAll = true },
                )
            }
        }

        composeRule.onNodeWithTag("favorites-sync-all", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("favorites-overflow").performClick()
        composeRule.onNodeWithTag("favorites-sync-all", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()

        assertTrue(syncAll)
    }

    private fun pin(id: Long, accountId: AccountId, path: String) = PinRow(
        id = id,
        accountId = accountId,
        remotePath = path,
        kind = PinKind.DIR,
        createdAt = 1L,
        status = PinStatus.HOLDING,
        localBytes = 1L,
    )
}
