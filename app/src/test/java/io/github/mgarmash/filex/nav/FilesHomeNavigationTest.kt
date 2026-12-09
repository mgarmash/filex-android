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
    fun deepLinkFolderKeepsServersThenStoragesInTheBackStack() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.openFolderInFilesHierarchy(first, "Files://docs/inbox")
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
    fun switchingRestoresOnlyTargetAccountLocationWithoutCrossingIdenticalFolderNames() {
        val navController = testNavHost()
        val locations = mapOf(
            first to "Files://first-storage/Reports",
            second to "Files://second-storage/Reports",
        )

        composeRule.runOnIdle {
            navController.replaceServerSubtreeWithAccount(first, locations)
        }
        composeRule.waitForIdle()
        assertEquals(first.value, currentFolder(navController).accountId)

        composeRule.runOnIdle {
            navController.replaceServerSubtreeWithAccount(second, locations)
        }
        composeRule.waitForIdle()

        val folder = currentFolder(navController)
        assertEquals(listOf("servers", "storages", "folder"), routeNames(navController))
        assertEquals(second.value, folder.accountId)
        assertEquals("Files://second-storage/Reports", folder.path)
    }

    @Test
    fun invalidRememberedLocationFallsBackToTargetStorageList() {
        val navController = testNavHost()

        composeRule.runOnIdle {
            navController.replaceServerSubtreeWithAccount(
                first,
                mapOf(first to "not-a-remote-path"),
            )
        }
        composeRule.waitForIdle()

        assertEquals(listOf("servers", "storages"), routeNames(navController))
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

        assertEquals(listOf("servers", "storages", "folder"), routeNames(activeController))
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
private fun TestFilesNavHost(navController: NavHostController) {
    NavHost(navController = navController, startDestination = Servers) {
        composable<Servers> { }
        composable<Storages> { }
        composable<Folder> { }
    }
}
