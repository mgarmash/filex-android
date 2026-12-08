package io.github.mgarmash.filex.ui.shell

import android.content.Intent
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.nav.About
import io.github.mgarmash.filex.nav.Account
import io.github.mgarmash.filex.nav.Folder
import io.github.mgarmash.filex.nav.Licenses
import io.github.mgarmash.filex.nav.More
import io.github.mgarmash.filex.nav.NotificationDeepLinkAction
import io.github.mgarmash.filex.nav.NotificationDeepLinkRouter
import io.github.mgarmash.filex.nav.NotificationSettings
import io.github.mgarmash.filex.nav.Notifications
import io.github.mgarmash.filex.nav.Offline
import io.github.mgarmash.filex.nav.PinDetail
import io.github.mgarmash.filex.nav.Onboarding
import io.github.mgarmash.filex.nav.Settings
import io.github.mgarmash.filex.nav.Shares
import io.github.mgarmash.filex.nav.Storages
import io.github.mgarmash.filex.nav.Transfers
import io.github.mgarmash.filex.ui.browse.FolderRoute
import io.github.mgarmash.filex.ui.browse.StoragesRoute
import io.github.mgarmash.filex.ui.offline.OfflineRoute
import io.github.mgarmash.filex.ui.offline.PinDetailRoute
import io.github.mgarmash.filex.ui.onboarding.OnboardingScreen
import io.github.mgarmash.filex.ui.settings.AboutRoute
import io.github.mgarmash.filex.ui.settings.LicensesRoute
import io.github.mgarmash.filex.ui.settings.SettingsRoute
import io.github.mgarmash.filex.ui.share.SharesRoute
import io.github.mgarmash.filex.ui.notifications.NotificationSettingsRoute
import io.github.mgarmash.filex.ui.notifications.NotificationsRoute
import io.github.mgarmash.filex.ui.transfers.TransfersScreen
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun FilexRoot(
    container: AppContainer,
    deepLinkIntent: Intent? = null,
    onDeepLinkConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val authState by container.accountRepository.authState.collectAsStateWithLifecycle()
    val initialized by container.accountRepository.initialized.collectAsStateWithLifecycle()

    if (!initialized) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (authState is AuthState.SignedOut) {
        SignedOutNavHost(container, modifier)
    } else {
        SignedInNavHost(
            container = container,
            authState = authState,
            deepLinkIntent = deepLinkIntent,
            onDeepLinkConsumed = onDeepLinkConsumed,
            modifier = modifier,
        )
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
    deepLinkIntent: Intent?,
    onDeepLinkConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val activeAccountId by container.accountRepository.activeAccountId.collectAsStateWithLifecycle()
    val unreadCountFlow = remember(container, activeAccountId) {
        activeAccountId?.let(container.notificationRepository::unreadCount) ?: flowOf(null)
    }
    val unreadCount by unreadCountFlow.collectAsStateWithLifecycle(initialValue = null)
    val moreServerUrl by container.accountRepository.serverUrl.collectAsStateWithLifecycle()
    val moreServerInfo by container.accountRepository.serverInfo.collectAsStateWithLifecycle()
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val resolvedServerUrls = remember { mutableMapOf<AccountId, String>() }
    val deepLinkRouter = NotificationDeepLinkRouter(
        serverUrlProvider = { accountId ->
            accountId?.let { id ->
                resolvedServerUrls[id] ?: accounts.firstOrNull { it.id == id }?.serverUrl
            } ?: container.accountRepository.serverUrl.value
        },
        accountExists = { accountId ->
            container.database.accountDao().get(accountId)?.serverUrl?.isNotBlank() == true
        },
    )
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    suspend fun selectAccountForIntent(intent: Intent): AccountId? {
        val explicitAccountId = intent.getStringExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID)?.let { raw ->
            runCatching { AccountId(raw) }.getOrNull()
        }
        val resolved = deepLinkRouter.resolveAccountId(
            accountId = explicitAccountId,
            hasAccountId = intent.hasExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID),
        )
        if (resolved != null) {
            container.database.accountDao().get(resolved)?.serverUrl?.takeUnless { it.isBlank() }?.let {
                resolvedServerUrls[resolved] = it
            }
            runCatching { container.accountRepository.selectActive(resolved) }
        }
        return resolved
    }

    fun performDeepLink(action: NotificationDeepLinkAction) {
        when (action) {
            is NotificationDeepLinkAction.OpenFolder -> navController.navigate(
                Folder(
                    path = action.path,
                    selectedPath = action.selectedPath,
                    trashPath = action.trashPath,
                ),
            )
            is NotificationDeepLinkAction.OpenBrowser -> uriHandler.openUri(action.url)
            NotificationDeepLinkAction.OpenNotifications -> navController.navigate(Notifications)
        }
    }

    fun openNotificationTarget(
        target: io.github.mgarmash.filex.api.NotificationTarget,
        notifId: Long,
        accountId: AccountId?,
    ) {
        performDeepLink(deepLinkRouter.actionFor(target, accountId))
        if (notifId > 0) {
            scope.launch {
                runCatching { accountId?.let { container.notificationRepository.markRead(it, notifId) } }
            }
        }
    }

    LaunchedEffect(deepLinkIntent) {
        val intent = deepLinkIntent ?: return@LaunchedEffect
        if (intent.getBooleanExtra(NotificationDeepLinkRouter.EXTRA_OPEN_NOTIFICATION_SETTINGS, false)) {
            val accountId = selectAccountForIntent(intent)
            if (accountId != null) {
                navController.navigate(NotificationSettings)
            } else {
                navController.navigate(Notifications)
            }
            onDeepLinkConsumed()
            return@LaunchedEffect
        }
        val pinId = intent.getLongExtra(NotificationDeepLinkRouter.EXTRA_PIN_ID, -1L)
        if (pinId >= 0) {
            if (selectAccountForIntent(intent) != null) {
                navController.navigate(PinDetail(pinId))
            } else {
                navController.navigate(Notifications)
            }
            onDeepLinkConsumed()
            return@LaunchedEffect
        }
        val link = deepLinkRouter.parseIntent(intent)
        if (link != null) {
            val accountId = selectAccountForIntent(intent)
            if (accountId == null) {
                navController.navigate(Notifications)
            } else {
                openNotificationTarget(link.target, link.notifId, accountId)
            }
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(container.notificationRepository, activeAccountId) {
        activeAccountId?.let { container.notificationRepository.refreshUnreadCount(it) }
    }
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
                FilexBottomBar(navController, unreadCount ?: 0)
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
                        initialSelectedPath = route.selectedPath,
                        initialTrashPath = route.trashPath,
                        onOpenFolder = { path -> navController.navigate(Folder(path)) },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Offline> {
                    OfflineRoute(
                        container = container,
                        onOpenPin = { pinId -> navController.navigate(PinDetail(pinId)) },
                        onOpenFolder = { path -> navController.navigate(Folder(path)) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<PinDetail> { entry ->
                    val route = entry.toRoute<PinDetail>()
                    PinDetailRoute(
                        container = container,
                        pinId = route.id,
                        onOpenFolder = { path -> navController.navigate(Folder(path)) },
                        onBack = { navController.popBackStack() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<Transfers> {
                    TransfersScreen(
                        repository = container.transferRepository,
                        activeAccountId = container.accountRepository.activeAccountId.collectAsStateWithLifecycle().value,
                        openFileBus = container.openFileBus,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<More> {
                    MoreScreen(
                        authState = authState,
                        unreadCount = unreadCount ?: 0,
                        serverUrl = moreServerUrl,
                        serverRelease = moreServerInfo?.let { info -> info.release.ifBlank { info.version } },
                        onAccount = { navController.navigate(Account) },
                        onNotifications = { navController.navigate(Notifications) },
                        onSettings = { navController.navigate(Settings) },
                        onShares = { navController.navigate(Shares) },
                        onAbout = { navController.navigate(About) },
                    )
                }
                composable<Shares> {
                    SharesRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Notifications> {
                    NotificationsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onOpenNotification = { row -> openNotificationTarget(row.target, row.id, activeAccountId) },
                        onOpenSettings = { navController.navigate(NotificationSettings) },
                    )
                }
                composable<Settings> {
                    SettingsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                        onNotifications = { navController.navigate(NotificationSettings) },
                    )
                }
                composable<NotificationSettings> {
                    NotificationSettingsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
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
private fun FilexBottomBar(navController: NavHostController, unreadCount: Int) {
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
            icon = {
                val badgeDescription = pluralStringResource(
                    R.plurals.notifications_unread_format,
                    unreadCount.coerceAtLeast(1),
                    unreadCount,
                )
                BadgedBox(
                    badge = {
                        if (unreadCount > 0) {
                            Badge {
                                Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                            }
                        }
                    },
                    modifier = if (unreadCount > 0) {
                        Modifier.semantics {
                            contentDescription = badgeDescription
                        }
                    } else {
                        Modifier
                    },
                ) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = null)
                }
            },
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
    unreadCount: Int,
    serverUrl: String?,
    serverRelease: String?,
    onAccount: () -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
    onShares: () -> Unit,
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
        val accountDetails = listOfNotNull(
            serverUrl?.let { stringResource(R.string.account_server_format, it) },
            serverRelease?.let { stringResource(R.string.server_version_format, it) },
        ).joinToString("\n").ifBlank { null }
        MoreRowCard(
            title = email ?: stringResource(R.string.account_title),
            supporting = accountDetails,
            onClick = onAccount,
            modifier = Modifier.padding(top = 16.dp),
        )
        MoreRowCard(
            title = stringResource(R.string.shares_title),
            supporting = stringResource(R.string.shares_menu_summary),
            onClick = onShares,
        )
        MoreRowCard(
            title = stringResource(R.string.notifications_title),
            supporting = if (unreadCount > 0) {
                pluralStringResource(R.plurals.notifications_unread_format, unreadCount, unreadCount)
            } else {
                null
            },
            onClick = onNotifications,
        )
        MoreRowCard(
            title = stringResource(R.string.settings_title),
            supporting = stringResource(R.string.settings_menu_summary),
            onClick = onSettings,
        )
        MoreRowCard(
            title = stringResource(R.string.about_title),
            supporting = stringResource(R.string.about_menu_summary),
            onClick = onAbout,
        )
    }
}

@Composable
private fun MoreRowCard(
    title: String,
    supporting: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .semantics(mergeDescendants = true) {}
            .clickable(
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { supporting?.let { Text(it) } },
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
    val authAccountId = when (authState) {
        is AuthState.SignedIn -> authState.accountId
        is AuthState.Reauthenticate -> authState.accountId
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
                            authAccountId?.let { repository.signOut(it) }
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
