package io.github.mgarmash.filex.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.nav.About
import io.github.mgarmash.filex.nav.AccountDetail
import io.github.mgarmash.filex.nav.AddAccount
import io.github.mgarmash.filex.nav.Diagnostics
import io.github.mgarmash.filex.nav.Favorites
import io.github.mgarmash.filex.nav.FilePreview
import io.github.mgarmash.filex.nav.Folder
import io.github.mgarmash.filex.nav.Licenses
import io.github.mgarmash.filex.nav.MediaViewer
import io.github.mgarmash.filex.nav.More
import io.github.mgarmash.filex.nav.NotificationSettings
import io.github.mgarmash.filex.nav.Notifications
import io.github.mgarmash.filex.nav.Onboarding
import io.github.mgarmash.filex.nav.PinDetail
import io.github.mgarmash.filex.nav.Servers
import io.github.mgarmash.filex.nav.Settings
import io.github.mgarmash.filex.nav.Shares
import io.github.mgarmash.filex.nav.Storages
import io.github.mgarmash.filex.nav.Transfers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FilexBottomNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val accountId = AccountId("00000000-0000-4000-8000-000000000001")

    @Test
    fun everyShellDestinationKeepsItsOwningBottomTab() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestShellNavHost(navController)
        }
        composeRule.waitForIdle()

        val cases = listOf(
            Servers to FilexBottomTab.FILES,
            Storages(accountId.value) to FilexBottomTab.FILES,
            Folder(accountId.value, "Files://docs") to FilexBottomTab.FILES,
            MediaViewer(accountId.value, "Files://videos/clip.mp4") to FilexBottomTab.FILES,
            FilePreview("/cache/open/file.txt", "text/plain") to FilexBottomTab.FILES,
            Favorites to FilexBottomTab.FAVORITES,
            PinDetail(accountId.value, 7L) to FilexBottomTab.FAVORITES,
            Transfers to FilexBottomTab.TRANSFERS,
            More to FilexBottomTab.MORE,
            Shares(accountId.value) to FilexBottomTab.MORE,
            Notifications(accountId.value) to FilexBottomTab.MORE,
            Settings() to FilexBottomTab.MORE,
            NotificationSettings(accountId.value) to FilexBottomTab.MORE,
            Diagnostics to FilexBottomTab.MORE,
            About to FilexBottomTab.MORE,
            Licenses to FilexBottomTab.MORE,
            AccountDetail(accountId.value) to FilexBottomTab.MORE,
            AddAccount to null,
            Onboarding() to null,
        )

        cases.forEach { (route, expectedTab) ->
            composeRule.runOnIdle { navController.navigate(route) }
            composeRule.waitForIdle()
            assertEquals(expectedTab, bottomTabForDestination(navController.currentDestination))
        }
    }

    @Test
    fun mediaViewerRouteRoundTripsEscapedMediaMetadata() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestShellNavHost(navController)
        }
        composeRule.waitForIdle()
        val expected = MediaViewer(
            accountId = accountId.value,
            path = "Files://media/clip #1.mp4",
            mimeType = "video/mp4",
            size = 12_345L,
            lastModified = 1_765_000_000_000L,
        )

        composeRule.runOnIdle { navController.navigate(expected) }
        composeRule.waitForIdle()

        var actual: MediaViewer? = null
        composeRule.runOnIdle {
            actual = navController.currentBackStackEntry?.toRoute<MediaViewer>()
        }
        assertEquals(expected, actual)
    }

    @Test
    fun filePreviewRouteRoundTripsEscapedLocalPath() {
        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            TestShellNavHost(navController)
        }
        composeRule.waitForIdle()
        val expected = FilePreview(
            filePath = "/cache/open/account/dir/file #1.txt",
            mimeType = "text/plain",
        )

        composeRule.runOnIdle { navController.navigate(expected) }
        composeRule.waitForIdle()

        var actual: FilePreview? = null
        composeRule.runOnIdle {
            actual = navController.currentBackStackEntry?.toRoute<FilePreview>()
        }
        assertEquals(expected, actual)
    }
}

@Composable
private fun TestShellNavHost(navController: NavHostController) {
    NavHost(navController = navController, startDestination = Servers) {
        composable<Servers> { }
        composable<Storages> { }
        composable<Folder> { }
        composable<MediaViewer> { }
        composable<FilePreview> { }
        composable<Favorites> { }
        composable<PinDetail> { }
        composable<Transfers> { }
        composable<More> { }
        composable<Shares> { }
        composable<Notifications> { }
        composable<Settings> { }
        composable<NotificationSettings> { }
        composable<Diagnostics> { }
        composable<About> { }
        composable<Licenses> { }
        composable<AccountDetail> { }
        composable<AddAccount> { }
        composable<Onboarding> { }
    }
}
