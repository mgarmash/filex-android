package io.github.mgarmash.filex.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.nav.About
import io.github.mgarmash.filex.nav.Account
import io.github.mgarmash.filex.nav.Folder
import io.github.mgarmash.filex.nav.Licenses
import io.github.mgarmash.filex.nav.More
import io.github.mgarmash.filex.nav.Notifications
import io.github.mgarmash.filex.nav.Offline
import io.github.mgarmash.filex.nav.Onboarding
import io.github.mgarmash.filex.nav.Settings
import io.github.mgarmash.filex.nav.Shares
import io.github.mgarmash.filex.nav.Storages
import io.github.mgarmash.filex.nav.Transfers
import io.github.mgarmash.filex.ui.browse.FolderRoute
import io.github.mgarmash.filex.ui.browse.StoragesRoute
import io.github.mgarmash.filex.ui.onboarding.OnboardingScreen
import io.github.mgarmash.filex.ui.settings.AboutRoute
import io.github.mgarmash.filex.ui.settings.LicensesRoute
import io.github.mgarmash.filex.ui.settings.NotificationSettingsRoute
import io.github.mgarmash.filex.ui.settings.SettingsRoute
import io.github.mgarmash.filex.ui.share.SharesRoute
import kotlinx.coroutines.launch

@Composable
fun FilexRoot(container: AppContainer, modifier: Modifier = Modifier) {
    val authState by container.accountRepository.authState.collectAsStateWithLifecycle()
    val initialized by container.accountRepository.initialized.collectAsStateWithLifecycle()

    if (!initialized) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (authState is AuthState.SignedOut) {
        SignedOutNavHost(container, modifier)
    } else {
        SignedInNavHost(container, authState, modifier)
    }
}

@Composable
private fun SignedOutNavHost(container: AppContainer, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = Onboarding(),
        modifier = modifier,
    ) {
        composable<Onboarding> { entry ->
            val route = entry.toRoute<Onboarding>()
            OnboardingScreen(
                repository = container.accountRepository,
                reauth = route.reauth,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SignedInNavHost(
    container: AppContainer,
    authState: AuthState,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val moreServerUrl by container.accountRepository.serverUrl.collectAsStateWithLifecycle()
    val moreServerInfo by container.accountRepository.serverInfo.collectAsStateWithLifecycle()
    val onBottomLevel = destination?.hasRoute<Storages>() == true ||
        destination?.hasRoute<Offline>() == true ||
        destination?.hasRoute<Transfers>() == true ||
        destination?.hasRoute<More>() == true

    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn && navController.currentDestination?.hasRoute<Onboarding>() == true) {
            navController.popBackStack()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (onBottomLevel) {
                FilexBottomBar(navController)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            (authState as? AuthState.Reauthenticate)?.let {
                ReauthBanner(
                    onSignInAgain = { navController.navigate(Onboarding(reauth = true)) },
                )
            }
            NavHost(
                navController = navController,
                startDestination = Storages,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable<Storages> {
                    StoragesRoute(
                        container = container,
                        onOpenStorage = { path -> navController.navigate(Folder(path)) },
                    )
                }
                composable<Folder> { entry ->
                    val route = entry.toRoute<Folder>()
                    FolderRoute(
                        container = container,
                        path = route.path,
                        onOpenFolder = { path -> navController.navigate(Folder(path)) },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Offline> {
                    ComingSoonScreen(stringResource(R.string.nav_offline))
                }
                composable<Transfers> {
                    ComingSoonScreen(stringResource(R.string.nav_transfers))
                }
                composable<More> {
                    MoreScreen(
                        authState = authState,
                        serverUrl = moreServerUrl,
                        serverRelease = moreServerInfo?.let { info -> info.release.ifBlank { info.version } },
                        onAccount = { navController.navigate(Account) },
                        onShares = { navController.navigate(Shares) },
                        onNotifications = { navController.navigate(Notifications) },
                        onSettings = { navController.navigate(Settings) },
                        onAbout = { navController.navigate(About) },
                    )
                }
                composable<Notifications> {
                    NotificationSettingsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Settings> {
                    SettingsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onNotifications = { navController.navigate(Notifications) },
                    )
                }
                composable<About> {
                    AboutRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onLicenses = { navController.navigate(Licenses) },
                    )
                }
                composable<Licenses> {
                    LicensesRoute(onBack = { navController.popBackStack() })
                }
                composable<Shares> {
                    SharesRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Account> {
                    AccountScreen(
                        container = container,
                        authState = authState,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Onboarding> { entry ->
                    val route = entry.toRoute<Onboarding>()
                    OnboardingScreen(
                        repository = container.accountRepository,
                        reauth = route.reauth,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilexBottomBar(navController: NavHostController) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    NavigationBar {
        NavigationBarItem(
            selected = destination?.hasRoute<Storages>() == true,
            onClick = { navController.navigate(Storages) { launchSingleTop = true } },
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_files)) },
        )
        NavigationBarItem(
            selected = destination?.hasRoute<Offline>() == true,
            onClick = { navController.navigate(Offline) { launchSingleTop = true } },
            icon = { Icon(Icons.Default.CloudOff, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_offline)) },
        )
        NavigationBarItem(
            selected = destination?.hasRoute<Transfers>() == true,
            onClick = { navController.navigate(Transfers) { launchSingleTop = true } },
            icon = { Icon(Icons.Default.SwapVert, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_transfers)) },
        )
        NavigationBarItem(
            selected = destination?.hasRoute<More>() == true,
            onClick = { navController.navigate(More) { launchSingleTop = true } },
            icon = { Icon(Icons.Default.MoreHoriz, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_more)) },
        )
    }
}

@Composable
private fun ReauthBanner(onSignInAgain: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.reauth_banner),
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSignInAgain) {
                Text(stringResource(R.string.sign_in_again))
            }
        }
    }
}

@Composable
private fun ComingSoonScreen(title: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(R.string.coming_soon),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun MoreScreen(
    authState: AuthState,
    serverUrl: String?,
    serverRelease: String?,
    onAccount: () -> Unit,
    onShares: () -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_more),
            style = MaterialTheme.typography.headlineSmall,
        )
        val email = when (authState) {
            is AuthState.SignedIn -> authState.account.email
            is AuthState.Reauthenticate -> authState.account.email
            AuthState.SignedOut -> null
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .clickable(onClick = onAccount),
        ) {
            ListItem(
                headlineContent = { Text(email ?: stringResource(R.string.account_title)) },
                supportingContent = {
                    Column {
                        serverUrl?.let { Text(stringResource(R.string.account_server_format, it)) }
                        serverRelease?.let { Text(stringResource(R.string.server_version_format, it)) }
                    }
                },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
            )
        }
        MoreNavigationCard(
            title = stringResource(R.string.shares_title),
            summary = stringResource(R.string.shares_menu_summary),
            onClick = onShares,
        )
        MoreNavigationCard(
            title = stringResource(R.string.notifications_settings_title),
            summary = stringResource(R.string.notifications_settings_summary),
            onClick = onNotifications,
        )
        MoreNavigationCard(
            title = stringResource(R.string.settings_title),
            summary = stringResource(R.string.settings_menu_summary),
            onClick = onSettings,
        )
        MoreNavigationCard(
            title = stringResource(R.string.about_title),
            summary = stringResource(R.string.about_menu_summary),
            onClick = onAbout,
        )
    }
}

@Composable
private fun MoreNavigationCard(title: String, summary: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clickable(onClick = onClick),
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(summary) },
            trailingContent = {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                )
            },
        )
    }
}

@Composable
private fun AccountScreen(
    container: AppContainer,
    authState: AuthState,
    onBack: () -> Unit,
) {
    val repository = container.accountRepository
    val serverUrl by repository.serverUrl.collectAsStateWithLifecycle()
    val serverInfo by repository.serverInfo.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var confirmVisible by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    val account = when (authState) {
        is AuthState.SignedIn -> authState.account
        is AuthState.Reauthenticate -> authState.account
        AuthState.SignedOut -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Text(
                text = stringResource(R.string.account_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        Card(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                account?.let {
                    Text(stringResource(R.string.account_email_format, it.email))
                }
                serverUrl?.let {
                    Text(stringResource(R.string.account_server_format, it))
                }
                serverInfo?.let {
                    Text(
                        stringResource(
                            R.string.server_version_format,
                            it.release.ifBlank { it.version },
                        ),
                    )
                }
            }
        }
        Button(
            onClick = { confirmVisible = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
        ) {
            Text(stringResource(R.string.sign_out))
        }
    }

    if (confirmVisible) {
        AlertDialog(
            onDismissRequest = { if (!signingOut) confirmVisible = false },
            title = { Text(stringResource(R.string.sign_out_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.sign_out_confirm_body))
                    TextButton(
                        onClick = {
                            serverUrl?.let { uriHandler.openUri("$it/drive/") }
                        },
                        enabled = serverUrl != null,
                    ) {
                        Text(stringResource(R.string.open_web_ui))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        signingOut = true
                        scope.launch {
                            repository.signOut()
                        }
                    },
                    enabled = !signingOut,
                ) {
                    Text(stringResource(R.string.confirm_sign_out))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmVisible = false },
                    enabled = !signingOut,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
