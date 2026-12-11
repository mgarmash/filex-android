package io.github.mgarmash.filex.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.mgarmash.filex.model.AccountId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FilesHomeNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val first = AccountId("00000000-0000-4000-8000-000000000001")
    private val second = AccountId("00000000-0000-4000-8000-000000000002")

    @Test
    fun multiAccountDeepLinkFolderKeepsServersThenStoragesInTheBackStack() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.openFolderInFilesHierarchy(
                accountId = first,
                path = "Files://docs/inbox",
                includeServersRoot = true,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("servers", "storages", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("servers", "storages"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("servers"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun singleAccountDeepLinkFolderStartsAtStoragesWithoutServers() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.openFolderInFilesHierarchy(
                accountId = first,
                path = "Files://docs/inbox",
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("storages"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun storageListCanBeTheSingleAccountFilesStartDestination() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestFilesNavHost(navController, startDestination = Storages(first.value))
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun openingRememberedLocationFromStorageStartKeepsOneStorageRoot() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestFilesNavHost(navController, startDestination = Storages(first.value))
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            navController.openServerLocation(
                first,
                mapOf(first to "Files://docs/inbox"),
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("storages"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun expandingToMultipleAccountsAddsServersBelowThePreservedFolderChain() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestFilesNavHost(navController, startDestination = Storages(first.value))
        }
        composeRule.waitForIdle()
        val folders = listOf(
            Folder(first.value, "Files://docs"),
            Folder(first.value, "Files://docs/inbox"),
        )

        composeRule.runOnIdle {
            navController.openFolderChainInFilesHierarchy(
                accountId = first,
                folders = folders,
                includeServersRoot = true,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("servers", "storages", "folder", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("servers"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun collapsingToSingleAccountPreservesTheWholeFolderChain() {
        val navController = testNavHost()
        val folders = listOf(
            Folder(first.value, "Files://docs"),
            Folder(first.value, "Files://docs/inbox"),
            Folder(first.value, "Files://docs/inbox/team"),
        )

        composeRule.runOnIdle {
            navController.openFolderChainInFilesHierarchy(
                accountId = first,
                folders = folders,
                includeServersRoot = true,
            )
        }
        composeRule.waitForIdle()
        assertEquals(listOf("servers", "storages", "folder", "folder", "folder"), routeNames(navController))

        composeRule.runOnIdle {
            navController.openFolderChainInFilesHierarchy(
                accountId = first,
                folders = folders,
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages", "folder", "folder", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("storages", "folder", "folder"), routeNames(navController))
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        composeRule.runOnIdle { assertTrue(navController.popBackStack()) }
        assertEquals(listOf("storages"), routeNames(navController))
        composeRule.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun folderChainForAccountUsesOnlyTheTrailingChainForThatAccount() {
        val stale = Folder(second.value, "Files://stale")
        val parent = Folder(first.value, "Files://docs")
        val leaf = Folder(first.value, "Files://docs/inbox")

        assertEquals(
            listOf(parent, leaf),
            folderChainForAccount(listOf(stale, parent, leaf), first),
        )
        assertEquals(
            emptyList<Folder>(),
            folderChainForAccount(listOf(parent, leaf, stale), first),
        )
    }

    @Test
    fun folderChainArrivalsAppendForwardAndTruncateBackwardNavigation() {
        val parent = Folder(first.value, "Files://docs")
        val leaf = Folder(first.value, "Files://docs/inbox")
        val child = Folder(first.value, "Files://docs/inbox/team")

        val forward = folderChainAfterArrival(
            folderChainAfterArrival(emptyList(), parent),
            leaf,
        )
        assertEquals(listOf(parent, leaf), forward)
        assertEquals(forward, folderChainAfterArrival(forward, leaf))
        assertEquals(
            listOf(parent, leaf, child),
            folderChainAfterArrival(forward, child),
        )
        assertEquals(listOf(parent), folderChainAfterArrival(forward, parent))
    }

    @Test
    fun openingRestoresOnlyTargetAccountLocationWithoutCrossingIdenticalFolderNames() {
        val navController = testNavHost()
        val locations = mapOf(
            first to "Files://first-storage/Reports",
            second to "Files://second-storage/Reports",
        )

        composeRule.runOnIdle {
            navController.openServerLocation(first, locations, includeServersRoot = true)
        }
        composeRule.waitForIdle()
        assertEquals(first.value, currentFolder(navController).accountId)

        composeRule.runOnIdle {
            navController.openServerLocation(second, locations, includeServersRoot = true)
        }
        composeRule.waitForIdle()

        val folder = currentFolder(navController)
        assertEquals(listOf("servers", "storages", "folder"), routeNames(navController))
        assertEquals(second.value, folder.accountId)
        assertEquals("Files://second-storage/Reports", folder.path)
    }

    @Test
    fun singleAccountRememberedLocationSitsAboveStorageListWithoutServers() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.openServerLocation(
                first,
                mapOf(first to "Files://private/Reports"),
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages", "folder"), routeNames(navController))
        assertEquals("Files://private/Reports", currentFolder(navController).path)
    }

    @Test
    fun invalidRememberedLocationFallsBackToTargetStorageList() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.openServerLocation(
                first,
                mapOf(first to "not-a-remote-path"),
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("storages"), routeNames(navController))
    }

    @Test
    fun specialCharactersAndLiteralEscapedSlashSurviveRouteSerializationAndRestore() {
        val path = "Files://shared/folder with spaces/100% legit/ümlaut #%?&/literal%2Fslash"
        var generation by mutableIntStateOf(0)
        var savedState: android.os.Bundle? = null
        lateinit var activeController: NavHostController
        composeRule.setContent {
            key(generation) {
                val controller = rememberNavController()
                if (generation == 1) {
                    remember {
                        controller.restoreState(savedState)
                        true
                    }
                }
                activeController = controller
                TestFilesNavHost(controller)
            }
        }
        composeRule.waitForIdle()

        val selectedPath = "$path/report #1.txt"
        val trashPath = "$path/old%2Fname.txt"
        composeRule.runOnIdle {
            activeController.openFolderInFilesHierarchy(
                accountId = first,
                path = path,
                selectedPath = selectedPath,
                trashPath = trashPath,
                includeServersRoot = false,
            )
        }
        composeRule.waitForIdle()
        val beforeRestore = currentFolder(activeController)
        assertEquals(first.value, beforeRestore.accountId)
        assertEquals(path, beforeRestore.path)
        assertEquals(selectedPath, beforeRestore.selectedPath)
        assertEquals(trashPath, beforeRestore.trashPath)
        savedState = composeRule.runOnIdle { activeController.saveState() }

        composeRule.runOnIdle { generation = 1 }
        composeRule.waitForIdle()

        assertEquals(listOf("storages", "folder"), routeNames(activeController))
        val restored = currentFolder(activeController)
        assertEquals(first.value, restored.accountId)
        assertEquals(path, restored.path)
        assertEquals(selectedPath, restored.selectedPath)
        assertEquals(trashPath, restored.trashPath)
    }

    private fun testNavHost(): NavHostController {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestFilesNavHost(navController)
        }
        composeRule.waitForIdle()
        return navController
    }

    private fun routeNames(navController: NavHostController): List<String> =
        navController.currentBackStack.value.mapNotNull { entry ->
            when {
                entry.destination.hasRoute<Servers>() -> "servers"
                entry.destination.hasRoute<Storages>() -> "storages"
                entry.destination.hasRoute<Folder>() -> "folder"
                else -> null
            }
        }

    private fun currentFolder(navController: NavHostController): Folder =
        navController.currentBackStackEntry!!.toRoute<Folder>()
}

@Composable
private fun TestFilesNavHost(
    navController: NavHostController,
    startDestination: Any = Servers,
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable<Servers> { }
        composable<Storages> { }
        composable<Folder> { }
        composable<Favorites> { }
    }
}
