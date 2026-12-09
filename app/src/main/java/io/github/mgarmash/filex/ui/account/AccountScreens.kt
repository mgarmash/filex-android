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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.model.AccountId

@Composable
fun AccountListRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: AccountViewModel = viewModel(factory = AccountViewModel.Factory(container.accountRepository))
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AccountListContent(
        state = state,
        onBack = onBack,
        onOpenAccount = onOpenAccount,
        onAddAccount = onAddAccount,
        modifier = modifier,
    )
}

@Composable
fun AccountListContent(
    state: AccountsUiState,
    onBack: () -> Unit,
    onOpenAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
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
                title = { Text(stringResource(R.string.accounts_title)) },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            items(state.items, key = { it.account.id.value }) { item ->
                ListItem(
                    headlineContent = {
                        Text(item.account.displayLabel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Column {
                            Text("${item.account.hostLabel()} · ${item.account.userLabel()}")
                            if (item.requiresReauth) {
                                Text(
                                    stringResource(R.string.account_needs_sign_in),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            } else if (item.active) {
                                Text(
                                    stringResource(R.string.active_account),
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    },
                    leadingContent = {
                        if (item.requiresReauth) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        } else if (item.active) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .clickable(role = Role.Button, onClickLabel = item.account.displayLabel()) {
                            onOpenAccount(item.account.id)
                        }
                        .testTag("account-row-${item.account.id.value}"),
                )
            }
            item(key = "add-account") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.add_account)) },
                    leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.add_account), onClick = onAddAccount)
                        .testTag("add-account-row"),
                )
            }
        }
    }
}

@Composable
fun AccountDetailRoute(
    container: AppContainer,
    accountId: AccountId,
    onBack: () -> Unit,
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
        onSelectActive = { viewModel.selectActive(accountId) },
        onRename = { renameVisible = true },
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
private fun AccountDetailContent(
    item: AccountListItem?,
    loaded: Boolean,
    onBack: () -> Unit,
    onSelectActive: () -> Unit,
    onRename: () -> Unit,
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
                        if (item.active) {
                            Text(
                                stringResource(R.string.active_account),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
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
                if (!item.active) {
                    OutlinedButton(onClick = onSelectActive, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.make_active_account))
                    }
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
