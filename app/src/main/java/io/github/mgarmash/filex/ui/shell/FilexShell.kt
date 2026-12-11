package io.github.mgarmash.filex.ui.shell

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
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
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.nav.About
import io.github.mgarmash.filex.nav.isValidRememberedServerPath
import io.github.mgarmash.filex.nav.openFolderInFilesHierarchy
import io.github.mgarmash.filex.nav.openServerLocation
import io.github.mgarmash.filex.nav.AccountDetail
import io.github.mgarmash.filex.nav.AddAccount
import io.github.mgarmash.filex.nav.Diagnostics
import io.github.mgarmash.filex.nav.Folder
import io.github.mgarmash.filex.nav.Licenses
import io.github.mgarmash.filex.nav.More
import io.github.mgarmash.filex.nav.NotificationDeepLinkAction
import io.github.mgarmash.filex.nav.NotificationDeepLinkRouter
import io.github.mgarmash.filex.nav.NotificationSettings
import io.github.mgarmash.filex.nav.Notifications
import io.github.mgarmash.filex.nav.Favorites
import io.github.mgarmash.filex.nav.Onboarding
import io.github.mgarmash.filex.nav.PinDetail
import io.github.mgarmash.filex.nav.Servers
import io.github.mgarmash.filex.nav.Settings
import io.github.mgarmash.filex.nav.Shares
import io.github.mgarmash.filex.nav.Storages
import io.github.mgarmash.filex.nav.Transfers
import io.github.mgarmash.filex.ui.account.AccountDetailRoute
import io.github.mgarmash.filex.ui.account.displayLabel
import io.github.mgarmash.filex.ui.account.hostLabel
import io.github.mgarmash.filex.ui.account.userLabel
import io.github.mgarmash.filex.ui.browse.FolderRoute
import io.github.mgarmash.filex.ui.browse.StoragesRoute
import io.github.mgarmash.filex.ui.notifications.NotificationSettingsRoute
import io.github.mgarmash.filex.ui.notifications.NotificationsRoute
import io.github.mgarmash.filex.ui.offline.OfflineRoute
import io.github.mgarmash.filex.ui.offline.PinDetailRoute
import io.github.mgarmash.filex.ui.onboarding.OnboardingScreen
import io.github.mgarmash.filex.ui.settings.AboutRoute
import io.github.mgarmash.filex.ui.settings.DiagnosticsRoute
import io.github.mgarmash.filex.ui.settings.LicensesRoute
import io.github.mgarmash.filex.ui.settings.SettingsRoute
import io.github.mgarmash.filex.ui.servers.ServersRoute
import io.github.mgarmash.filex.ui.share.SharesRoute
import io.github.mgarmash.filex.ui.transfers.TransfersScreen
import kotlinx.coroutines.launch

@Composable
fun FilexRoot(
    container: AppContainer,
    deepLinkIntent: Intent? = null,
    onDeepLinkConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val initialized by container.accountRepository.initialized.collectAsStateWithLifecycle()
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = null)

    val accountList = accounts
    if (!initialized || accountList == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else if (accountList.isEmpty()) {
        SignedOutNavHost(container, modifier)
    } else {
        SignedInNavHost(
            container = container,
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
                reauthAccountId = route.accountId?.let(::parseAccountId),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SignedInNavHost(
    container: AppContainer,
    deepLinkIntent: Intent?,
    onDeepLinkConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val authStates by container.accountRepository.observeAuthStates().collectAsStateWithLifecycle(initialValue = emptyMap())
    val serverLocations by container.settingsStore.serverLocations.collectAsStateWithLifecycle(initialValue = emptyMap())
    val unreadCounts by container.notificationRepository.observeUnreadCounts().collectAsStateWithLifecycle(initialValue = emptyMap())
    val totalUnreadCount = accounts.sumOf { unreadCounts[it.id] ?: 0 }
    val resolvedServerUrls = remember { mutableMapOf<AccountId, String>() }
    val deepLinkRouter = NotificationDeepLinkRouter(
        serverUrlProvider = { accountId ->
            accountId?.let { id ->
                resolvedServerUrls[id] ?: accounts.firstOrNull { it.id == id }?.serverUrl
            }
        },
        accountExists = { accountId ->
            container.database.accountDao().get(accountId)?.serverUrl?.isNotBlank() == true
        },
    )
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var invalidAccountLink by remember { mutableStateOf(false) }

    fun navigateFilesHome() {
        invalidAccountLink = false
        navController.navigate(Servers) {
            popUpTo<Servers> { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openInvalidAccountFallback() {
        invalidAccountLink = true
        navController.navigate(Servers) {
            popUpTo<Servers> { inclusive = true }
            launchSingleTop = true
        }
    }

    fun openServer(accountId: AccountId) {
        invalidAccountLink = false
        navController.openServerLocation(accountId, serverLocations)
    }

    fun openFolderInHierarchy(
        accountId: AccountId,
        path: String,
        selectedPath: String? = null,
        trashPath: String? = null,
    ) {
        navController.openFolderInFilesHierarchy(
            accountId = accountId,
            path = path,
            selectedPath = selectedPath,
            trashPath = trashPath,
        )
    }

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
        }
        return resolved
    }

    fun performDeepLink(action: NotificationDeepLinkAction, accountId: AccountId) {
        invalidAccountLink = false
        when (action) {
            is NotificationDeepLinkAction.OpenFolder -> openFolderInHierarchy(
                accountId = accountId,
                path = action.path,
                selectedPath = action.selectedPath,
                trashPath = action.trashPath,
            )
            is NotificationDeepLinkAction.OpenBrowser -> uriHandler.openUri(action.url)
            NotificationDeepLinkAction.OpenNotifications -> navController.navigate(Notifications(accountId.value))
        }
    }

    fun openNotificationTarget(
        target: io.github.mgarmash.filex.api.NotificationTarget,
        notifId: Long,
        accountId: AccountId?,
    ) {
        if (accountId != null) {
            performDeepLink(deepLinkRouter.actionFor(target, accountId), accountId)
        } else {
            openInvalidAccountFallback()
        }
        if (notifId > 0) {
            scope.launch {
                runCatching { accountId?.let { container.notificationRepository.markRead(it, notifId) } }
            }
        }
    }

    LaunchedEffect(backStackEntry?.id) {
        val entry = backStackEntry ?: return@LaunchedEffect
        when {
            entry.destination.hasRoute<Folder>() -> {
                val route = entry.toRoute<Folder>()
                parseAccountId(route.accountId)?.let { accountId ->
                    container.settingsStore.setServerLocation(
                        accountId,
                        route.path.takeIf(::isValidRememberedServerPath),
                    )
                }
            }
            entry.destination.hasRoute<Storages>() -> {
                val route = entry.toRoute<Storages>()
                parseAccountId(route.accountId)?.let { accountId ->
                    container.settingsStore.setServerLocation(accountId, null)
                }
            }
        }
    }

    LaunchedEffect(deepLinkIntent) {
        val intent = deepLinkIntent ?: return@LaunchedEffect
        if (intent.getBooleanExtra(NotificationDeepLinkRouter.EXTRA_OPEN_NOTIFICATION_SETTINGS, false)) {
            val accountId = selectAccountForIntent(intent)
            if (accountId != null) {
                navController.navigate(NotificationSettings(accountId.value))
            } else {
                openInvalidAccountFallback()
            }
            onDeepLinkConsumed()
            return@LaunchedEffect
        }
        val pinId = intent.getLongExtra(NotificationDeepLinkRouter.EXTRA_PIN_ID, -1L)
        if (pinId >= 0) {
            val accountId = selectAccountForIntent(intent)
            if (accountId != null) {
                navController.navigate(PinDetail(accountId = accountId.value, id = pinId))
            } else {
                openInvalidAccountFallback()
            }
            onDeepLinkConsumed()
            return@LaunchedEffect
        }
        val link = deepLinkRouter.parseIntent(intent)
        if (link != null) {
            val accountId = selectAccountForIntent(intent)
            if (accountId == null) {
                openInvalidAccountFallback()
            } else {
                openNotificationTarget(link.target, link.notifId, accountId)
            }
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(container.notificationRepository, accounts.map { it.id }) {
        accounts.forEach { account ->
            container.notificationRepository.refreshUnreadCount(account.id)
        }
    }

    val onBottomLevel = destination?.hasRoute<Servers>() == true ||
        destination?.hasRoute<Storages>() == true ||
        destination?.hasRoute<Favorites>() == true ||
        destination?.hasRoute<Transfers>() == true ||
        destination?.hasRoute<More>() == true

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (onBottomLevel) {
                FilexBottomBar(
                    navController = navController,
                    unreadCount = totalUnreadCount,
                    onFiles = ::navigateFilesHome,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            accounts.forEach { account ->
                (authStates[account.id] as? AuthState.Reauthenticate)?.let { reauth ->
                    ReauthBanner(
                        accountName = account.displayLabel(),
                        onSignInAgain = {
                            navController.navigate(Onboarding(reauth = true, accountId = reauth.accountId.value))
                        },
                    )
                }
            }
            NavHost(
                navController = navController,
                startDestination = Servers,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable<Servers> {
                    ServersRoute(
                        container = container,
                        invalidAccountLink = invalidAccountLink,
                        onOpenAccount = ::openServer,
                        onAddAccount = { navController.navigate(AddAccount) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<Storages> { entry ->
                    val route = entry.toRoute<Storages>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        StoragesRoute(
                            container = container,
                            accountId = accountId,
                            onOpenStorage = { path ->
                                navController.navigate(Folder(accountId = accountId.value, path = path))
                            },
                        )
                    }
                }
                composable<Folder> { entry ->
                    val route = entry.toRoute<Folder>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        if (!isValidRememberedServerPath(route.path)) {
                            LaunchedEffect(route.accountId, route.path) {
                                navController.navigate(Storages(accountId.value)) {
                                    popUpTo<Servers>()
                                    launchSingleTop = true
                                }
                            }
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            FolderRoute(
                                container = container,
                                accountId = accountId,
                                path = route.path,
                                initialSelectedPath = route.selectedPath,
                                initialTrashPath = route.trashPath,
                                onOpenFolder = { path ->
                                    navController.navigate(Folder(accountId = accountId.value, path = path))
                                },
                                onBack = { navController.popBackStack() },
                                onMissingLocation = {
                                    navController.navigate(Storages(accountId.value)) {
                                        popUpTo<Servers>()
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }
                    }
                }
                composable<Favorites> {
                    OfflineRoute(
                        container = container,
                        onOpenPin = { accountId, pinId ->
                            navController.navigate(PinDetail(accountId = accountId.value, id = pinId))
                        },
                        onOpenFolder = { accountId, path, selectedPath ->
                            openFolderInHierarchy(accountId, path, selectedPath)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<PinDetail> { entry ->
                    val route = entry.toRoute<PinDetail>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        PinDetailRoute(
                            container = container,
                            accountId = accountId,
                            pinId = route.id,
                            onOpenFolder = { path ->
                                openFolderInHierarchy(accountId, path)
                            },
                            onBack = { navController.popBackStack() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                composable<Transfers> {
                    TransfersScreen(
                        repository = container.transferRepository,
                        accountLabels = accounts.associate { it.id to it.displayLabel() },
                        openFileBus = container.openFileBus,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<More> {
                    MoreScreen(
                        accounts = accounts,
                        authStates = authStates,
                        unreadCounts = unreadCounts,
                        onAccount = { accountId -> navController.navigate(AccountDetail(accountId.value)) },
                        onAddAccount = { navController.navigate(AddAccount) },
                        onSettings = { navController.navigate(Settings) },
                        onDiagnostics = { navController.navigate(Diagnostics) },
                        onLicenses = { navController.navigate(Licenses) },
                        onAbout = { navController.navigate(About) },
                    )
                }
                composable<Shares> { entry ->
                    val route = entry.toRoute<Shares>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        SharesRoute(
                            container = container,
                            accountId = accountId,
                            accountLabel = accounts.firstOrNull { it.id == accountId }?.displayLabel(),
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
                composable<Notifications> { entry ->
                    val route = entry.toRoute<Notifications>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        NotificationsRoute(
                            container = container,
                            accountId = accountId,
                            accountLabel = accounts.firstOrNull { it.id == accountId }?.displayLabel(),
                            onBack = { navController.popBackStack() },
                            onOpenNotification = { row -> openNotificationTarget(row.target, row.id, accountId) },
                            onOpenSettings = { navController.navigate(NotificationSettings(accountId.value)) },
                        )
                    }
                }
                composable<Settings> {
                    SettingsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Diagnostics> {
                    DiagnosticsRoute(
                        container = container,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<NotificationSettings> { entry ->
                    val route = entry.toRoute<NotificationSettings>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        NotificationSettingsRoute(
                            container = container,
                            accountId = accountId,
                            onBack = { navController.popBackStack() },
                        )
                    }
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
                composable<AccountDetail> { entry ->
                    val route = entry.toRoute<AccountDetail>()
                    AccountScopedDestination(
                        rawAccountId = route.accountId,
                        accounts = accounts,
                        onInvalidAccount = ::openInvalidAccountFallback,
                    ) { accountId ->
                        AccountDetailRoute(
                            container = container,
                            accountId = accountId,
                            onBack = { navController.popBackStack() },
                            onOpenNotifications = {
                                navController.navigate(Notifications(it.value))
                            },
                            onOpenNotificationSettings = {
                                navController.navigate(NotificationSettings(it.value))
                            },
                            onOpenShares = {
                                navController.navigate(Shares(it.value))
                            },
                            onReauthenticate = {
                                navController.navigate(Onboarding(reauth = true, accountId = it.value))
                            },
                            onSignedOut = {
                                navController.navigate(Servers) {
                                    popUpTo<Servers> { inclusive = true }
                                }
                            },
                        )
                    }
                }
                composable<AddAccount> {
                    OnboardingScreen(
                        repository = container.accountRepository,
                        reauth = false,
                        onAuthenticated = ::openServer,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                composable<Onboarding> { entry ->
                    val route = entry.toRoute<Onboarding>()
                    OnboardingScreen(
                        repository = container.accountRepository,
                        reauth = route.reauth,
                        reauthAccountId = route.accountId?.let(::parseAccountId),
                        onAuthenticated = { navController.popBackStack() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private fun parseAccountId(raw: String): AccountId? = runCatching { AccountId(raw) }.getOrNull()

@Composable
private fun AccountScopedDestination(
    rawAccountId: String,
    accounts: List<ServerAccount>,
    onInvalidAccount: () -> Unit,
    content: @Composable (AccountId) -> Unit,
) {
    val accountId = parseAccountId(rawAccountId)
    val invalid = accountId == null || (accounts.isNotEmpty() && accounts.none { it.id == accountId })
    if (invalid) {
        LaunchedEffect(rawAccountId, accounts.size) {
            if (accountId == null || accounts.isNotEmpty()) onInvalidAccount()
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        content(accountId)
    }
}

@Composable
private fun FilexBottomBar(
    navController: NavHostController,
    unreadCount: Int,
    onFiles: () -> Unit,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    NavigationBar {
        NavigationBarItem(
            selected = destination?.hasRoute<Servers>() == true || destination?.hasRoute<Storages>() == true,
            onClick = onFiles,
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_files)) },
        )
        NavigationBarItem(
            selected = destination?.hasRoute<Favorites>() == true,
            onClick = { navController.navigate(Favorites) { launchSingleTop = true } },
            icon = { Icon(Icons.Default.Star, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_favorites)) },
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
private fun ReauthBanner(accountName: String, onSignInAgain: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.reauth_banner_account, accountName),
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
internal fun MoreScreen(
    accounts: List<ServerAccount>,
    authStates: Map<AccountId, AuthState>,
    unreadCounts: Map<AccountId, Int>,
    onAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    onSettings: () -> Unit,
    onDiagnostics: () -> Unit,
    onLicenses: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_more),
            style = MaterialTheme.typography.headlineSmall,
        )

        MoreSection(title = stringResource(R.string.accounts_title)) {
            accounts.forEachIndexed { index, account ->
                val requiresReauth = authStates[account.id] is AuthState.Reauthenticate
                val accountDetails = "${account.hostLabel()} · ${account.userLabel()}"
                val unreadCount = unreadCounts[account.id] ?: 0
                MoreRow(
                    title = account.displayLabel(),
                    supporting = if (unreadCount > 0) {
                        "$accountDetails · " + pluralStringResource(
                            R.plurals.notifications_unread_format,
                            unreadCount,
                            unreadCount,
                        )
                    } else {
                        accountDetails
                    },
                    testTag = "more-account-row-${account.id.value}",
                    leadingContent = if (requiresReauth) {
                        {
                            Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = stringResource(R.string.account_needs_sign_in),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = { onAccount(account.id) },
                )
                if (index < accounts.lastIndex) HorizontalDivider()
            }
            if (accounts.isNotEmpty()) HorizontalDivider()
            MoreRow(
                title = stringResource(R.string.add_account),
                supporting = null,
                testTag = "more-add-account-row",
                leadingContent = {
                    Icon(Icons.Default.Add, contentDescription = null)
                },
                onClick = onAddAccount,
            )
        }

        MoreSection(title = stringResource(R.string.app_section)) {
            MoreRow(
                title = stringResource(R.string.settings_title),
                supporting = stringResource(R.string.settings_menu_summary),
                testTag = "more-settings-row",
                onClick = onSettings,
            )
            HorizontalDivider()
            MoreRow(
                title = stringResource(R.string.settings_diagnostics_section),
                supporting = stringResource(R.string.diagnostics_menu_summary),
                testTag = "more-diagnostics-row",
                onClick = onDiagnostics,
            )
            HorizontalDivider()
            MoreRow(
                title = stringResource(R.string.open_source_licenses),
                supporting = stringResource(R.string.open_source_licenses_summary),
                testTag = "more-licenses-row",
                onClick = onLicenses,
            )
            HorizontalDivider()
            MoreRow(
                title = stringResource(R.string.about_title),
                supporting = stringResource(R.string.about_menu_summary),
                testTag = "more-about-row",
                onClick = onAbout,
            )
        }
    }
}

@Composable
private fun MoreSection(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 6.dp),
    )
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            content()
        }
    }
}

@Composable
private fun MoreRow(
    title: String,
    supporting: String?,
    testTag: String,
    onClick: () -> Unit,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { supporting?.let { Text(it) } },
        leadingContent = leadingContent,
        trailingContent = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .clickable(
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(testTag),
    )
}
