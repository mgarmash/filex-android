package io.github.mgarmash.filex.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount

data class AccountSwitcherItem(
    val account: ServerAccount,
    val active: Boolean,
    val requiresReauth: Boolean,
    val hasProblem: Boolean = false,
)

@Composable
fun AccountSwitcher(
    items: List<AccountSwitcherItem>,
    currentAccountId: AccountId,
    onSelect: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier,
    showAddAccount: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val current = items.firstOrNull { it.account.id == currentAccountId }?.account

    Box(modifier = modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("account-switcher"),
        ) {
            Text(
                text = current?.displayLabel() ?: stringResource(R.string.choose_account),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(R.string.switch_account),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                item.account.displayLabel(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${item.account.hostLabel()} · ${item.account.userLabel()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.requiresReauth) {
                                Text(
                                    stringResource(R.string.account_needs_sign_in),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else if (item.hasProblem) {
                                Text(
                                    stringResource(R.string.server_status_attention),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        if (item.requiresReauth || item.hasProblem) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        }
                    },
                    trailingIcon = {
                        if (item.active) {
                            Icon(Icons.Default.Check, contentDescription = stringResource(R.string.active_account))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(item.account.id)
                    },
                    modifier = Modifier.testTag("account-switcher-${item.account.id.value}"),
                )
            }
            if (showAddAccount) {
                if (items.isNotEmpty()) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_account)) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onAddAccount()
                    },
                    modifier = Modifier.testTag("account-switcher-add"),
                )
            }
        }
    }
}

@Composable
fun AccountNavigationList(
    items: List<AccountSwitcherItem>,
    currentAccountId: AccountId,
    onSelect: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.accounts_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        items.forEach { item ->
            val selected = item.account.id == currentAccountId
            ListItem(
                headlineContent = {
                    Text(
                        item.account.displayLabel(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                supportingContent = {
                    Column {
                        Text(
                            "${item.account.hostLabel()} · ${item.account.userLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.requiresReauth) {
                            Text(
                                stringResource(R.string.account_needs_sign_in),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (item.hasProblem) {
                            Text(
                                stringResource(R.string.server_status_attention),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                leadingContent = {
                    if (item.requiresReauth || item.hasProblem) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    }
                },
                trailingContent = {
                    if (selected) {
                        Icon(Icons.Default.Check, contentDescription = stringResource(R.string.active_account))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .clickable(
                        onClickLabel = stringResource(R.string.switch_account_format, item.account.displayLabel()),
                        role = Role.Button,
                    ) { onSelect(item.account.id) }
                    .testTag("wide-account-row-${item.account.id.value}"),
            )
        }
        if (items.isNotEmpty()) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        ListItem(
            headlineContent = { Text(stringResource(R.string.add_account)) },
            leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .clickable(
                    onClickLabel = stringResource(R.string.add_account),
                    role = Role.Button,
                    onClick = onAddAccount,
                )
                .testTag("wide-account-add"),
        )
    }
}
