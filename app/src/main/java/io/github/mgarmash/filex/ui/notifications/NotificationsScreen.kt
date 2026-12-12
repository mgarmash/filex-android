@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.notifications

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.api.BellNotification
import io.github.mgarmash.filex.data.repo.BellState
import io.github.mgarmash.filex.model.AccountId
import java.time.Instant
import kotlinx.coroutines.launch

@Composable
fun NotificationsRoute(
    container: AppContainer,
    accountId: AccountId,
    onBack: () -> Unit,
    onOpenNotification: (BellNotification) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val repository = container.notificationRepository
    val state by repository.observeBell(accountId).collectAsStateWithLifecycle(initialValue = BellState())
    val scope = rememberCoroutineScope()

    LaunchedEffect(repository, accountId) {
        repository.refreshBell(accountId)
        repository.refreshUnreadCount(accountId)
    }

    NotificationsContent(
        state = state,
        onBack = onBack,
        onRefresh = {
            scope.launch {
                repository.refreshBell(accountId)
                repository.refreshUnreadCount(accountId)
            }
        },
        onLoadMore = {
            scope.launch { repository.loadMoreBell(accountId) }
        },
        onMarkAllRead = {
            scope.launch { runCatching { repository.markAllRead(accountId) } }
        },
        onOpenNotification = onOpenNotification,
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

@Composable
fun NotificationsContent(
    state: BellState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenNotification: (BellNotification) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.notifications_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { expanded = true },
                            modifier = Modifier.testTag("notifications-overflow"),
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.notification_actions),
                            )
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.mark_all_read)) },
                                enabled = state.items.any { it.readAt == null },
                                onClick = {
                                    expanded = false
                                    onMarkAllRead()
                                },
                                modifier = Modifier.testTag("mark-all-read"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notification_settings_title)) },
                                onClick = {
                                    expanded = false
                                    onOpenSettings()
                                },
                                modifier = Modifier.testTag("notification-settings-menu-item"),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.items.isEmpty() && state.refreshing -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.items.isEmpty() -> EmptyNotificationsState(error = state.error, onRetry = onRefresh)
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (state.error) {
                        item(key = "error") {
                            Text(
                                text = stringResource(R.string.notifications_refresh_error),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(items = state.items, key = { it.id }) { item ->
                        NotificationRow(
                            item = item,
                            onClick = { onOpenNotification(item) },
                        )
                        HorizontalDivider()
                    }
                    if (state.canLoadMore) {
                        item(key = "load-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Button(onClick = onLoadMore) {
                                    Text(stringResource(R.string.load_more))
                                }
                            }
                        }
                    } else if (state.loadingMore) {
                        item(key = "loading-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: BellNotification, onClick: () -> Unit) {
    val context = LocalContext.current
    val stateText = stringResource(
        if (item.readAt == null) R.string.notification_unread else R.string.notification_read,
    )
    ListItem(
        headlineContent = {
            Text(
                text = item.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Column {
                if (item.body.isNotBlank()) {
                    Text(
                        text = item.body,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = formatNotificationTime(context, item.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        leadingContent = {
            if (item.readAt == null) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            } else {
                Box(modifier = Modifier.size(10.dp))
            }
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                stateDescription = stateText
            }
            .clickable(
                onClickLabel = stringResource(R.string.open),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("notification-row-${item.id}"),
    )
}

@Composable
private fun EmptyNotificationsState(error: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(
                if (error) R.string.notifications_refresh_error else R.string.notifications_empty_title,
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 96.dp),
        )
        if (!error) {
            Text(
                text = stringResource(R.string.notifications_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (error) {
            TextButton(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}

internal fun formatNotificationTime(context: android.content.Context, instant: Instant?): String {
    if (instant == null) return ""
    return DateUtils.getRelativeTimeSpanString(
        instant.toEpochMilli(),
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}
