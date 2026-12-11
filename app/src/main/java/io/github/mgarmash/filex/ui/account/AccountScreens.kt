@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.account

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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.model.AccountId

@Composable
fun AccountDetailRoute(
    container: AppContainer,
    accountId: AccountId,
    onBack: () -> Unit,
    onOpenNotifications: (AccountId) -> Unit,
    onOpenNotificationSettings: (AccountId) -> Unit,
    onOpenShares: (AccountId) -> Unit,
    onReauthenticate: (AccountId) -> Unit,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: AccountViewModel = viewModel(factory = AccountViewModel.Factory(container.accountRepository))
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val item = state.items.firstOrNull { it.account.id == accountId }
    var renameVisible by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(viewModel, accountId) {
        viewModel.events.collect { event ->
            if (event == AccountsEvent.AccountSignedOut) onSignedOut()
        }
    }

    AccountDetailContent(
        item = item,
        loaded = state.loaded,
        onBack = onBack,
        onRename = { renameVisible = true },
        onOpenNotifications = { onOpenNotifications(accountId) },
        onOpenNotificationSettings = { onOpenNotificationSettings(accountId) },
        onOpenShares = { onOpenShares(accountId) },
        onReauthenticate = { onReauthenticate(accountId) },
        onSignOut = { confirmSignOut = true },
        modifier = modifier,
    )

    if (renameVisible && item != null) {
        RenameAccountDialog(
            initialName = item.account.displayName.orEmpty(),
            onDismiss = { renameVisible = false },
            onSave = { name ->
                renameVisible = false
                viewModel.rename(accountId, name)
            },
        )
    }

    if (confirmSignOut && item != null) {
        AlertDialog(
            onDismissRequest = { if (!item.signingOut) confirmSignOut = false },
            title = { Text(stringResource(R.string.sign_out_account_confirm_title, item.account.displayLabel())) },
            text = {
                Column {
                    Text(stringResource(R.string.sign_out_account_confirm_body))
                    TextButton(onClick = { uriHandler.openUri("${item.account.serverUrl}/drive/") }) {
                        Text(stringResource(R.string.open_web_ui))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.signOut(accountId)
                    },
                    enabled = !item.signingOut,
                    modifier = Modifier.testTag("confirm-sign-out-account"),
                ) {
                    if (item.signingOut) {
                        CircularProgressIndicator(modifier = Modifier.padding(horizontal = 8.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.confirm_sign_out))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }, enabled = !item.signingOut) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun AccountDetailContent(
    item: AccountListItem?,
    loaded: Boolean,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenShares: () -> Unit,
    onReauthenticate: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.account_title)) },
            )
        },
    ) { innerPadding ->
        when {
            item == null && !loaded -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            item == null -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.account_not_found)) }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.account.displayLabel(),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onRename) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.rename_account))
                            }
                        }
                        Text(stringResource(R.string.account_server_format, item.account.serverUrl))
                        Text(stringResource(R.string.account_email_format, item.account.userLabel()))
                        item.account.serverInfo?.let { info ->
                            Text(stringResource(R.string.server_version_format, info.release.ifBlank { info.version }))
                        }
                        if (item.requiresReauth) {
                            Text(
                                stringResource(R.string.account_needs_sign_in),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    AccountNavigationRow(
                        title = stringResource(R.string.notifications_title),
                        summary = stringResource(R.string.account_notifications_summary),
                        testTag = "account-notifications-row",
                        onClick = onOpenNotifications,
                    )
                    HorizontalDivider()
                    AccountNavigationRow(
                        title = stringResource(R.string.notification_settings_title),
                        summary = stringResource(R.string.notifications_settings_summary),
                        testTag = "account-notification-settings-row",
                        onClick = onOpenNotificationSettings,
                    )
                    HorizontalDivider()
                    AccountNavigationRow(
                        title = stringResource(R.string.shares_title),
                        summary = stringResource(R.string.account_shares_summary),
                        testTag = "account-shares-row",
                        onClick = onOpenShares,
                    )
                }
                if (item.requiresReauth) {
                    Button(onClick = onReauthenticate, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sign_in_again))
                    }
                }
                Button(
                    onClick = onSignOut,
                    enabled = !item.signingOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.sign_out))
                }
            }
        }
    }
}

@Composable
private fun AccountNavigationRow(
    title: String,
    summary: String,
    testTag: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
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

@Composable
private fun RenameAccountDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    var value by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_account)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(R.string.account_display_name_label)) },
                supportingText = { Text(stringResource(R.string.account_display_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("account-display-name-field"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(value.trim().takeUnless { it.isEmpty() }) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
