@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.mgarmash.filex.ui.offline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CloudDownload as CloudDownloadFilled
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CloudDownload as CloudDownloadOutlined
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.repo.PinResult
import io.github.mgarmash.filex.data.repo.UnpinResult
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.data.db.SyncIssueRow
import io.github.mgarmash.filex.sync.SyncIssueKind
import io.github.mgarmash.filex.open.MediaPlaybackRouting
import io.github.mgarmash.filex.open.OpenFileMimeTypes
import io.github.mgarmash.filex.ui.account.displayLabel
import io.github.mgarmash.filex.ui.files.fileTypeIcon
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import io.github.mgarmash.filex.work.SyncPinExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

@Serializable
internal data class PinRunSummary(
    val planned: Int = 0,
    val applied: Int = 0,
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val removedHere: Int = 0,
    val removedServer: Int = 0,
    val conflicts: Int = 0,
    val identical: Int = 0,
    val held: Int = 0,
    val failed: Int = 0,
    val durationMs: Long = 0,
    val status: String = "",
)

internal fun decodePinRunSummary(raw: String?): PinRunSummary? =
    raw?.let { runCatching { json.decodeFromString<PinRunSummary>(it) }.getOrNull() }

private const val FRESHNESS_TICK_MS = 30_000L

@Composable
fun OfflineRoute(
    container: AppContainer,
    onOpenFolder: (AccountId, String, String?) -> Unit,
    onOpenMedia: (AccountId, RemoteEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val viewModel: OfflineViewModel = viewModel(
        factory = OfflineViewModel.Factory(
            context = context,
            pinRepository = container.pinRepository,
            syncScheduler = container.syncScheduler,
            settingsStore = container.settingsStore,
            workManager = container.workManager,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val removed = stringResource(R.string.removed_from_favorites)
    val offlineEnabled = stringResource(R.string.offline_sync_enabled)
    val offlineDisabled = stringResource(R.string.offline_sync_disabled)
    val failed = stringResource(R.string.favorite_error)
    val transferEnqueued = stringResource(R.string.transfer_enqueued)
    val notAvailableOffline = stringResource(R.string.not_available_offline)
    var decision by remember { mutableStateOf<OfflineEvent.NeedsDecision?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun openFavorite(pin: PinRow) {
        if (pin.kind == PinKind.DIR) {
            onOpenFolder(pin.accountId, pin.remotePath, null)
            return
        }
        scope.launch {
            val remote = runCatching { RemotePath.parse(pin.remotePath) }.getOrNull()
            val cached = remote?.let { container.database.remoteEntryDao().get(pin.accountId, pin.remotePath) }
            val mediaEntry = remote?.let {
                RemoteEntry(
                    path = it,
                    type = EntryType.FILE,
                    size = cached?.size ?: 0L,
                    lastModified = cached?.lastModified ?: 0L,
                    nodeId = cached?.nodeId ?: 0L,
                    mimeType = cached?.mime,
                    thumbUrl = cached?.thumbUrl,
                )
            }
            if (mediaEntry != null && MediaPlaybackRouting.supportsInAppPlayback(remote.name, cached?.mime)) {
                onOpenMedia(pin.accountId, mediaEntry)
                return@launch
            }
            val local = container.pinRepository.localFile(pin.accountId, pin.remotePath)
            if (local != null) {
                container.openFileBus.emit(OpenFileRequest(local, null, OpenFileAction.VIEW))
            } else if (!state.networkAvailable) {
                snackbarHostState.showSnackbar(notAvailableOffline)
            } else {
                askNotificationPermission()
                container.transferRepository.enqueueDownload(
                    accountId = pin.accountId,
                    entry = RemoteEntry(
                        path = RemotePath.parse(pin.remotePath),
                        type = EntryType.FILE,
                        size = 0L,
                        lastModified = 0L,
                        nodeId = 0L,
                        mimeType = null,
                        thumbUrl = null,
                    ),
                    purpose = TransferPurpose.OPEN,
                )
                snackbarHostState.showSnackbar(transferEnqueued)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                OfflineEvent.Removed -> snackbarHostState.showSnackbar(removed)
                OfflineEvent.OfflineEnabled -> snackbarHostState.showSnackbar(offlineEnabled)
                OfflineEvent.OfflineDisabled -> snackbarHostState.showSnackbar(offlineDisabled)
                OfflineEvent.ActionFailed -> snackbarHostState.showSnackbar(failed)
                is OfflineEvent.CoveredByParent -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.available_via_parent_format, event.parentPath)
                )
                is OfflineEvent.NeedsDecision -> decision = event
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            FavoritesTopBar(
                syncAllEnabled = state.pins.any { it.pin.offlineEnabled } && !state.actionInProgress,
                onSyncAll = viewModel::syncAll,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        OfflineContent(
            state = state,
            accountLabels = accounts.associate { account -> account.id to account.displayLabel() },
            onOpenFavorite = ::openFavorite,
            onRemove = viewModel::remove,
            onEnableOffline = viewModel::enableOffline,
            onDisableOffline = viewModel::disableOffline,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }

    decision?.let { pending ->
        UnpinDecisionDialog(
            decision = pending.decision,
            onDismiss = { decision = null },
            onSyncNow = {
                decision = null
                viewModel.syncNow(pending.pin)
            },
            onDiscard = {
                decision = null
                if (pending.disableOnly) {
                    viewModel.disableOffline(pending.pin, discardLocalChanges = true)
                } else {
                    viewModel.remove(pending.pin, discardLocalChanges = true)
                }
            },
        )
    }
}

internal fun groupPinsByAccount(
    pins: List<PinListItem>,
    accountLabels: Map<AccountId, String>,
): List<Pair<AccountId, List<PinListItem>>> = pins
    .groupBy { it.pin.accountId }
    .entries
    .sortedBy { (accountLabels[it.key] ?: it.key.value).lowercase() }
    .map { it.key to it.value }

@Composable
internal fun FavoritesTopBar(
    syncAllEnabled: Boolean,
    onSyncAll: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.nav_favorites)) },
        actions = {
            Box {
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.testTag("favorites-overflow"),
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.favorites_actions),
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sync_all)) },
                        enabled = syncAllEnabled,
                        onClick = {
                            expanded = false
                            onSyncAll()
                        },
                        modifier = Modifier.testTag("favorites-sync-all"),
                    )
                }
            }
        },
    )
}

@Composable
fun OfflineContent(
    state: OfflineUiState,
    accountLabels: Map<AccountId, String>,
    onOpenFavorite: (PinRow) -> Unit,
    onRemove: (PinRow) -> Unit,
    onEnableOffline: (PinRow) -> Unit,
    onDisableOffline: (PinRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.testTag("offline-list"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (state.pins.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Default.Star, contentDescription = null)
                    Text(stringResource(R.string.no_pins_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.no_pins_body), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        groupPinsByAccount(state.pins, accountLabels).forEach { (accountId, accountPins) ->
            item(key = "account-header-${accountId.value}") {
                Text(
                    text = accountLabels[accountId] ?: accountId.value,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("offline-account-header-${accountId.value}"),
                )
            }
            items(accountPins, key = { "pin-${it.pin.id}" }) { item ->
                PinListRow(
                    item = item,
                    networkAvailable = state.networkAvailable,
                    onClick = { onOpenFavorite(item.pin) },
                    onRemove = { onRemove(item.pin) },
                    onOfflineToggle = { enabled ->
                        if (enabled) onEnableOffline(item.pin) else onDisableOffline(item.pin)
                    },
                )
            }
        }
    }
}

@Composable
fun PinListRow(
    item: PinListItem,
    networkAvailable: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onOfflineToggle: (Boolean) -> Unit,
) {
    val pin = item.pin
    val coveringPin = item.coveringPin
    val inheritedOffline = !pin.offlineEnabled && coveringPin != null
    val displayName = favoriteDisplayName(pin)
    val offlineActionLabel = when {
        pin.offlineEnabled -> stringResource(R.string.disable_offline_sync)
        inheritedOffline -> stringResource(R.string.available_via_parent_format, coveringPin.remotePath)
        else -> stringResource(R.string.enable_offline_sync)
    }
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .clickable(
                onClickLabel = stringResource(R.string.open),
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("pin-row-${pin.id}"),
        leadingContent = {
            Icon(
                if (pin.kind == PinKind.DIR) {
                    Icons.Default.Folder
                } else {
                    fileTypeIcon(OpenFileMimeTypes.family(displayName, null))
                },
                contentDescription = null,
            )
        },
        headlineContent = {
            Text(displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            if (pin.offlineEnabled) {
                Column {
                    PinFreshnessChip(
                        freshness = item.freshness,
                        lastSuccessAt = pin.lastSuccessAt,
                        networkAvailable = networkAvailable,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    item.progress?.let { progress ->
                        val total = progress.progress.getInt(SyncPinExecutor.PROGRESS_TOTAL, 0)
                        val done = progress.progress.getInt(SyncPinExecutor.PROGRESS_DONE, 0)
                        LinearProgressIndicator(
                            progress = { if (total > 0) done.toFloat() / total else 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onOfflineToggle(!pin.offlineEnabled) },
                    enabled = pin.offlineEnabled || !inheritedOffline,
                    modifier = Modifier.testTag("pin-offline-toggle-${pin.id}"),
                ) {
                    Icon(
                        imageVector = if (pin.offlineEnabled || inheritedOffline) {
                            Icons.Filled.CloudDownloadFilled
                        } else {
                            Icons.Outlined.CloudDownloadOutlined
                        },
                        contentDescription = offlineActionLabel,
                        tint = when {
                            pin.offlineEnabled -> MaterialTheme.colorScheme.primary
                            inheritedOffline -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("pin-favorite-toggle-${pin.id}"),
                ) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = stringResource(R.string.remove_from_favorites),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
    )
}

private fun favoriteDisplayName(pin: PinRow): String {
    val remote = runCatching { RemotePath.parse(pin.remotePath) }.getOrNull()
    return remote?.name?.ifEmpty { remote.storage }
        ?: pin.remotePath.substringAfterLast('/').ifEmpty { pin.remotePath }
}

@Composable
fun pinStatusText(pin: PinRow): String = when (pin.status) {
    PinStatus.IDLE -> stringResource(R.string.pin_status_idle)
    PinStatus.QUEUED -> stringResource(R.string.pin_status_queued)
    PinStatus.SYNCING -> stringResource(R.string.pin_status_syncing)
    PinStatus.ERROR -> stringResource(R.string.pin_status_error)
    PinStatus.REMOTE_MISSING -> stringResource(R.string.pin_status_missing_server)
    PinStatus.LOCAL_MISSING -> stringResource(R.string.pin_status_missing_local)
    PinStatus.HOLDING -> pluralStringResource(R.plurals.pin_status_holding, pin.heldCount, pin.heldCount)
    PinStatus.AUTH_REQUIRED -> stringResource(R.string.pin_status_auth)
}

@Composable
fun UnpinDecisionDialog(
    decision: UnpinResult.NeedsDecision,
    onDismiss: () -> Unit,
    onSyncNow: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unpin_changes_title)) },
        text = {
            val uploads = pluralStringResource(
                R.plurals.unpin_pending_uploads,
                decision.uploads,
                decision.uploads,
            )
            val deletions = pluralStringResource(
                R.plurals.unpin_pending_deletions,
                decision.deletes,
                decision.deletes,
            )
            Text(stringResource(R.string.unpin_changes_body, uploads, deletions))
        },
        confirmButton = { TextButton(onClick = onSyncNow) { Text(stringResource(R.string.sync_now)) } },
        dismissButton = {
            Row {
                TextButton(onClick = onDiscard) { Text(stringResource(R.string.discard_local_changes)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
fun PinDetailRoute(
    container: AppContainer,
    accountId: AccountId,
    pinId: Long,
    onOpenFolder: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pin by remember(container, accountId, pinId) { container.database.pinDao().observeById(accountId, pinId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val issues by remember(container, accountId, pinId, pin?.accountId) {
        pin?.accountId?.let { container.database.syncIssueDao().observeForPin(it, pinId) }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val resources = LocalResources.current
    val syncInterval by container.settingsStore.syncInterval.collectAsStateWithLifecycle(initialValue = SyncInterval.H1)
    val networkAvailable by remember(context) { networkAvailableFlow(context.applicationContext) }
        .collectAsStateWithLifecycle(initialValue = isNetworkAvailable(context))
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pinId) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(FRESHNESS_TICK_MS)
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var decision by remember { mutableStateOf<Pair<UnpinResult.NeedsDecision, Boolean>?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val removed = stringResource(R.string.removed_from_favorites)
    val offlineEnabled = stringResource(R.string.offline_sync_enabled)
    val offlineDisabled = stringResource(R.string.offline_sync_disabled)
    val failed = stringResource(R.string.favorite_error)

    suspend fun enqueueManualSync(row: PinRow) {
        if (row.status != PinStatus.SYNCING) container.pinRepository.markQueued(row.accountId, pinId)
        container.syncScheduler.enqueuePin(
            row.accountId,
            pinId,
            io.github.mgarmash.filex.sync.RunMode.MANUAL,
            expedited = true,
            replaceWhenIdle = true,
        )
    }

    fun enableOffline(row: PinRow) {
        scopeLaunch(scope) {
            when (val result = container.pinRepository.enableOffline(row.accountId, pinId)) {
                is PinResult.Pinned -> {
                    result.absorbedPinIds.forEach { container.syncScheduler.cancelPin(row.accountId, it) }
                    enqueueManualSync(row)
                    snackbarHostState.showSnackbar(offlineEnabled)
                }
                is PinResult.AlreadyPinned -> snackbarHostState.showSnackbar(offlineEnabled)
                is PinResult.CoveredByParent -> snackbarHostState.showSnackbar(
                    resources.getString(R.string.available_via_parent_format, result.parentPath)
                )
                is PinResult.Error -> snackbarHostState.showSnackbar(failed)
            }
        }
    }

    fun disableOffline(row: PinRow, discard: Boolean = false) {
        scopeLaunch(scope) {
            container.syncScheduler.cancelPin(row.accountId, pinId)
            when (val result = container.pinRepository.disableOffline(row.accountId, pinId, discard)) {
                UnpinResult.Removed -> snackbarHostState.showSnackbar(offlineDisabled)
                is UnpinResult.NeedsDecision -> decision = result to true
                UnpinResult.Missing, is UnpinResult.Error -> snackbarHostState.showSnackbar(failed)
            }
        }
    }

    fun unpin(discard: Boolean = false) {
        scopeLaunch(scope) {
            when (val result = pin?.let { row -> container.pinRepository.unpin(row.accountId, pinId, discard) } ?: UnpinResult.Missing) {
                UnpinResult.Removed -> {
                    snackbarHostState.showSnackbar(removed)
                    onBack()
                }
                is UnpinResult.NeedsDecision -> decision = result to false
                UnpinResult.Missing, is UnpinResult.Error -> snackbarHostState.showSnackbar(failed)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pin_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        pin?.let { row ->
            PinDetailContent(
                pin = row,
                issues = issues,
                freshness = classifyPinFreshness(row, syncInterval, nowMillis),
                networkAvailable = networkAvailable,
                onSyncNow = {
                    scopeLaunch(scope) { enqueueManualSync(row) }
                },
                onUploadHeld = {
                    scopeLaunch(scope) {
                        container.database.pinDao().updateHold(row.accountId, pinId, holding = false, heldCount = 0)
                        container.database.pinDao().updateStatus(row.accountId, pinId, io.github.mgarmash.filex.data.db.PinStatus.QUEUED, null)
                        container.syncScheduler.enqueuePin(row.accountId, pinId, io.github.mgarmash.filex.sync.RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
                    }
                },
                onEnableOffline = { enableOffline(row) },
                onDisableOffline = { disableOffline(row) },
                onOpen = {
                    val remote = RemotePath.parse(row.remotePath)
                    val openPath = if (row.kind == PinKind.FILE) remote.parent().toString() else row.remotePath
                    onOpenFolder(openPath)
                },
                onOpenParent = { onOpenFolder(RemotePath.parse(row.remotePath).parent().toString()) },
                onRemove = { unpin(false) },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }

    decision?.let { (value, disableOnly) ->
        UnpinDecisionDialog(
            decision = value,
            onDismiss = { decision = null },
            onSyncNow = {
                decision = null
                scopeLaunch(scope) {
                    pin?.let { row -> enqueueManualSync(row) }
                }
            },
            onDiscard = {
                decision = null
                pin?.let { row ->
                    if (disableOnly) disableOffline(row, discard = true) else unpin(true)
                }
            },
        )
    }
}

private fun scopeLaunch(scope: kotlinx.coroutines.CoroutineScope, block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
    scope.launch(block = block)
}

@Composable
private fun PinDetailContent(
    pin: PinRow,
    issues: List<SyncIssueRow>,
    freshness: PinFreshness,
    networkAvailable: Boolean,
    onSyncNow: () -> Unit,
    onUploadHeld: () -> Unit,
    onEnableOffline: () -> Unit,
    onDisableOffline: () -> Unit,
    onOpen: () -> Unit,
    onOpenParent: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val offlineSyncLabel = stringResource(R.string.offline_sync)
    val run = decodePinRunSummary(pin.lastRunJson)
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(pin.remotePath.substringAfterLast('/').ifEmpty { pin.remotePath }, style = MaterialTheme.typography.headlineSmall)
        Text(pin.remotePath, style = MaterialTheme.typography.bodyMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                offlineSyncLabel,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = pin.offlineEnabled,
                onCheckedChange = { enabled -> if (enabled) onEnableOffline() else onDisableOffline() },
                modifier = Modifier
                    .semantics { contentDescription = offlineSyncLabel }
                    .testTag("pin-detail-offline-toggle"),
            )
        }
        if (pin.offlineEnabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinFreshnessChip(
                    freshness = freshness,
                    lastSuccessAt = pin.lastSuccessAt,
                    networkAvailable = networkAvailable,
                )
                Text(pinStatusText(pin))
            }
            pin.statusDetail?.takeIf { it.isNotBlank() }?.let { detail ->
                Text(detail, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.local_size_format, Formatter.formatShortFileSize(context, pin.localBytes)))
            val lastSuccessAt = pin.lastSuccessAt
            Text(
                if (lastSuccessAt != null) {
                    stringResource(R.string.last_success_format, formatLastSyncRelative(lastSuccessAt))
                } else {
                    stringResource(R.string.never_synced)
                },
            )
        } else {
            Text(stringResource(R.string.favorite_bookmark_only), style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pin.offlineEnabled) {
                Button(onClick = onSyncNow) { Text(stringResource(R.string.sync_now)) }
            }
            OutlinedButton(onClick = onOpen) { Text(stringResource(R.string.open_folder)) }
            OutlinedButton(onClick = onRemove) { Text(stringResource(R.string.remove_from_favorites)) }
        }

        if (pin.offlineEnabled && pin.status == PinStatus.HOLDING) {
            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pluralStringResource(R.plurals.hold_card_body, pin.heldCount, pin.heldCount))
                    Button(onClick = onUploadHeld) { Text(stringResource(R.string.upload_them)) }
                }
            }
        }
        if (pin.offlineEnabled && pin.status == PinStatus.REMOTE_MISSING) {
            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null)
                        Text(stringResource(R.string.missing_server_body), modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = onOpenParent) { Text(stringResource(R.string.open_parent_folder)) }
                }
            }
        }

        if (pin.offlineEnabled) {
            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.last_run_title), style = MaterialTheme.typography.titleMedium)
                    if (run != null) {
                        Text(
                            stringResource(
                                R.string.last_run_summary_format,
                                run.planned,
                                run.applied,
                                run.uploaded,
                                run.downloaded,
                                run.removedHere,
                                run.removedServer,
                                run.conflicts,
                                run.identical,
                                run.held,
                                run.failed,
                                run.durationMs,
                            ),
                        )
                    } else {
                        Text(stringResource(R.string.never_synced))
                    }
                }
            }

            Card {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.issues_title), style = MaterialTheme.typography.titleMedium)
                    if (issues.isEmpty()) {
                        Text(stringResource(R.string.no_issues))
                    } else {
                        issues.take(20).forEach { issue ->
                            Text(
                                when (issue.kind) {
                                    SyncIssueKind.CONFLICT_COPY -> stringResource(R.string.issue_conflict_copy, issue.rel)
                                    SyncIssueKind.MIXED -> stringResource(R.string.issue_mixed, issue.rel)
                                    SyncIssueKind.NAME_TOO_LONG -> stringResource(R.string.issue_name_too_long, issue.rel)
                                    else -> stringResource(R.string.issue_failed, issue.rel)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (issue.detail.isNotBlank()) {
                                Text(issue.detail, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
