@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.servers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.account.displayLabel
import io.github.mgarmash.filex.ui.account.hostLabel
import io.github.mgarmash.filex.ui.account.userLabel

enum class ServerSyncPresentation {
    NO_PINS,
    IDLE,
    QUEUED,
    SYNCING,
    ATTENTION,
    REAUTH,
    SIGNING_OUT,
}

data class ServerListItem(
    val account: ServerAccount,
    val active: Boolean,
    val requiresReauth: Boolean,
    val signingOut: Boolean,
    val pinStatuses: List<PinStatus>,
    val hasFailedTransfer: Boolean = false,
) {
    val syncPresentation: ServerSyncPresentation
        get() = serverSyncPresentation(requiresReauth, signingOut, pinStatuses, hasFailedTransfer)
}

fun serverSyncPresentation(
    requiresReauth: Boolean,
    signingOut: Boolean,
    pinStatuses: List<PinStatus>,
    hasFailedTransfer: Boolean = false,
): ServerSyncPresentation = when {
    signingOut -> ServerSyncPresentation.SIGNING_OUT
    requiresReauth -> ServerSyncPresentation.REAUTH
    hasFailedTransfer -> ServerSyncPresentation.ATTENTION
    pinStatuses.any {
        it == PinStatus.ERROR ||
            it == PinStatus.REMOTE_MISSING ||
            it == PinStatus.LOCAL_MISSING ||
            it == PinStatus.HOLDING ||
            it == PinStatus.AUTH_REQUIRED
    } -> ServerSyncPresentation.ATTENTION
    pinStatuses.any { it == PinStatus.SYNCING } -> ServerSyncPresentation.SYNCING
    pinStatuses.any { it == PinStatus.QUEUED } -> ServerSyncPresentation.QUEUED
    pinStatuses.isEmpty() -> ServerSyncPresentation.NO_PINS
    else -> ServerSyncPresentation.IDLE
}

@Composable
fun ServersRoute(
    container: AppContainer,
    invalidAccountLink: Boolean,
    onOpenAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val activeAccountId by container.accountRepository.activeAccountId.collectAsStateWithLifecycle()
    val authStates by container.accountRepository.observeAuthStates().collectAsStateWithLifecycle(initialValue = emptyMap())
    val signingOut by container.accountRepository.signingOutAccountIds.collectAsStateWithLifecycle()
    val pins by container.pinRepository.observeAllPins().collectAsStateWithLifecycle(initialValue = emptyList())
    val transfers by container.transferRepository.observeQueue().collectAsStateWithLifecycle(initialValue = emptyList())

    val items = accounts.map { account ->
        ServerListItem(
            account = account,
            active = account.id == activeAccountId,
            requiresReauth = authStates[account.id] is AuthState.Reauthenticate,
            signingOut = account.id in signingOut,
            pinStatuses = pins.filter { it.accountId == account.id }.map { it.status },
            hasFailedTransfer = transfers.any { it.accountId == account.id && it.state == TransferState.FAILED },
        )
    }

    ServersContent(
        items = items,
        invalidAccountLink = invalidAccountLink,
        onOpenAccount = onOpenAccount,
        onAddAccount = onAddAccount,
        modifier = modifier,
    )
}

@Composable
fun ServersContent(
    items: List<ServerListItem>,
    invalidAccountLink: Boolean,
    onOpenAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.servers_title)) },
                actions = {
                    IconButton(
                        onClick = onAddAccount,
                        modifier = Modifier.testTag("servers-add-account-action"),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_account))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            if (invalidAccountLink) {
                item(key = "invalid-account-link") {
                    InvalidAccountLinkCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("servers-invalid-account-error"),
                    )
                }
            }
            items(items, key = { it.account.id.value }) { item ->
                ServerRow(
                    item = item,
                    onClick = { onOpenAccount(item.account.id) },
                )
            }
            item(key = "add-account") {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.add_account)) },
                    leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .clickable(
                            onClickLabel = stringResource(R.string.add_account),
                            role = Role.Button,
                            onClick = onAddAccount,
                        )
                        .testTag("servers-add-account-row"),
                )
            }
        }
    }
}

@Composable
private fun InvalidAccountLinkCard(modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null)
            Column {
                Text(
                    stringResource(R.string.invalid_account_link_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(R.string.invalid_account_link_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ServerRow(
    item: ServerListItem,
    onClick: () -> Unit,
) {
    val statusText = serverSyncPresentationText(item.syncPresentation)
    val label = item.account.displayLabel()
    ListItem(
        headlineContent = {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                Text(
                    "${item.account.hostLabel()} · ${item.account.userLabel()}",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        statusText,
                        color = when (item.syncPresentation) {
                            ServerSyncPresentation.ATTENTION,
                            ServerSyncPresentation.REAUTH,
                            -> MaterialTheme.colorScheme.error
                            ServerSyncPresentation.SYNCING,
                            ServerSyncPresentation.QUEUED,
                            -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (item.active) {
                        Text(
                            stringResource(R.string.active_account),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        leadingContent = {
            when {
                item.syncPresentation == ServerSyncPresentation.REAUTH ||
                    item.syncPresentation == ServerSyncPresentation.ATTENTION -> {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                }
                item.active -> {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                else -> {
                    Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        },
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                stateDescription = statusText
            }
            .clickable(
                onClickLabel = stringResource(R.string.open_server_format, label),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("server-row-${item.account.id.value}"),
    )
}

@Composable
private fun serverSyncPresentationText(presentation: ServerSyncPresentation): String = stringResource(
    when (presentation) {
        ServerSyncPresentation.NO_PINS -> R.string.server_status_no_pins
        ServerSyncPresentation.IDLE -> R.string.server_status_sync_idle
        ServerSyncPresentation.QUEUED -> R.string.server_status_sync_queued
        ServerSyncPresentation.SYNCING -> R.string.server_status_syncing
        ServerSyncPresentation.ATTENTION -> R.string.server_status_attention
        ServerSyncPresentation.REAUTH -> R.string.account_needs_sign_in
        ServerSyncPresentation.SIGNING_OUT -> R.string.server_status_signing_out
    },
)
