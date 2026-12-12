@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.mgarmash.filex.ui.browse

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.api.CreatedShare
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.ui.offline.PinBadgeIcon
import io.github.mgarmash.filex.ui.offline.PinBadgeState
import io.github.mgarmash.filex.data.repo.FavoriteResult
import io.github.mgarmash.filex.data.repo.PinResult
import io.github.mgarmash.filex.data.repo.RefreshError
import io.github.mgarmash.filex.data.repo.UnpinResult
import io.github.mgarmash.filex.data.repo.ShareCreateResult
import io.github.mgarmash.filex.data.repo.ShareError
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.data.repo.UploadCollisionDecision
import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.data.settings.BrowseSortDirection
import io.github.mgarmash.filex.data.settings.BrowseSortField
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.open.MediaPlaybackRouting
import io.github.mgarmash.filex.open.OpenFileMimeTypes
import io.github.mgarmash.filex.ui.files.fileTypeIcon
import io.github.mgarmash.filex.ui.offline.UnpinDecisionDialog
import io.github.mgarmash.filex.ui.share.CreatedShareSheet
import io.github.mgarmash.filex.ui.share.ShareLinkCreateDialog
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun StoragesRoute(
    container: AppContainer,
    accountId: AccountId,
    onOpenStorage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: BrowseViewModel = viewModel(
        factory = BrowseViewModel.Factory(
            accountId = accountId,
            path = io.github.mgarmash.filex.data.repo.BrowseRepository.STORAGES_PARENT,
            context = LocalContext.current,
            repository = container.browseRepository,
            settingsStore = container.settingsStore,
            pinRepository = container.pinRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    StoragesContent(
        state = state,
        onRefresh = viewModel::refresh,
        onOpenStorage = onOpenStorage,
        modifier = modifier,
    )
}

@Composable
fun FolderRoute(
    container: AppContainer,
    accountId: AccountId,
    path: String,
    initialSelectedPath: String? = null,
    initialTrashPath: String? = null,
    onOpenFolder: (String) -> Unit,
    onOpenMedia: (RemoteEntry) -> Unit,
    onBack: () -> Unit,
    onMissingLocation: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val viewModel: BrowseViewModel = viewModel(
        factory = BrowseViewModel.Factory(
            accountId = accountId,
            path = path,
            context = LocalContext.current,
            repository = container.browseRepository,
            settingsStore = container.settingsStore,
            pinRepository = container.pinRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.refreshError) {
        if (state.refreshError == RefreshError.NOT_FOUND) onMissingLocation()
    }
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val currentAccount = remember(accounts, accountId) { accounts.firstOrNull { it.id == accountId } }
    val serverBaseUrl = currentAccount?.serverUrl
    val serverInfo = currentAccount?.serverInfo
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var detailsEntry by remember { mutableStateOf<RemoteEntry?>(null) }
    var actionsEntry by remember { mutableStateOf<RemoteEntry?>(null) }
    var deleteCandidate by remember { mutableStateOf<RemoteEntry?>(null) }
    var newFolderVisible by remember { mutableStateOf(false) }
    var shareEntry by remember { mutableStateOf<RemoteEntry?>(null) }
    var shareCreateBusy by remember { mutableStateOf(false) }
    var shareCreateError by remember { mutableStateOf<ShareError?>(null) }
    var createdShare by remember { mutableStateOf<CreatedShare?>(null) }
    var saveAsEntry by remember { mutableStateOf<RemoteEntry?>(null) }
    var uploadCollision by remember { mutableStateOf<PendingUploadCollision?>(null) }
    var unpinDecision by remember { mutableStateOf<Triple<RemoteEntry, UnpinResult.NeedsDecision, Boolean>?>(null) }
    val pins by container.pinRepository.observePins(accountId).collectAsStateWithLifecycle(initialValue = emptyList())
    val transfers by container.transferRepository.observeQueue().collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadProgress = remember(transfers) {
        transfers.filter {
            it.accountId == accountId &&
                it.direction == TransferDirection.DOWN &&
                (it.state == TransferState.QUEUED || it.state == TransferState.RUNNING)
        }.associate { it.remotePath to (it.bytesDone to it.size) }
    }

    val transferEnqueuedMessage = stringResource(R.string.transfer_enqueued)
    val notAvailableOfflineMessage = stringResource(R.string.not_available_offline)
    val favoriteErrorMessage = stringResource(R.string.favorite_error)
    val addedFavoriteMessage = stringResource(R.string.added_to_favorites)
    val alreadyFavoriteMessage = stringResource(R.string.already_favorite)
    val removedFavoriteMessage = stringResource(R.string.removed_from_favorites)
    val offlineEnabledMessage = stringResource(R.string.offline_sync_enabled)
    val offlineDisabledMessage = stringResource(R.string.offline_sync_disabled)
    val uploadsEnqueuedMessage = stringResource(R.string.uploads_enqueued)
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
    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            saveAsEntry?.let { OpenFileMimeTypes.resolve(it.mimeType, it.path.name).value } ?: "*/*",
        ),
    ) { uri ->
        val entry = saveAsEntry
        saveAsEntry = null
        if (uri != null && entry != null) {
            askNotificationPermission()
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            scope.launch {
                container.transferRepository.enqueueDownload(
                    accountId = accountId,
                    entry = entry,
                    purpose = TransferPurpose.SAVE_AS,
                    destinationUri = uri.toString(),
                )
                snackbarHostState.showSnackbar(transferEnqueuedMessage)
            }
        }
    }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            askNotificationPermission()
            scope.launch {
                enqueueUploadsWithCollisions(
                    context = context,
                    repository = container.transferRepository,
                    accountId = accountId,
                    dir = RemotePath.parse(path),
                    entries = state.entries,
                    uris = uris,
                    onCollision = { uploadCollision = it },
                    clearCollision = { uploadCollision = null },
                )
                snackbarHostState.showSnackbar(uploadsEnqueuedMessage)
            }
        }
    }

    val folderCreatedMessage = stringResource(R.string.folder_created)
    val deletedMessage = stringResource(R.string.deleted_to_trash)
    val actionFailedMessage = stringResource(R.string.action_failed)
    val trashMessage = stringResource(R.string.trash_item_message)
    val openInBrowserLabel = stringResource(R.string.open_in_browser)
    val uriHandler = LocalUriHandler.current
    var handledTrashPath by remember(path, initialTrashPath) { mutableStateOf<String?>(null) }
    var consumedSelectedPath by remember(path, initialSelectedPath) { mutableStateOf(false) }

    fun exactPin(entry: RemoteEntry) = pins.firstOrNull { it.remotePath == entry.path.toString() }
    fun coveringPin(entry: RemoteEntry) = pins
        .filter { it.offlineEnabled }
        .filter { io.github.mgarmash.filex.data.repo.PinRepository.rowCovers(it.remotePath, it.kind, entry.path) }
        .maxByOrNull { it.remotePath.length }

    fun openPinnedOrRemote(entry: RemoteEntry, action: OpenFileAction, forceExternal: Boolean = false) {
        detailsEntry = null
        scope.launch {
            val pin = coveringPin(entry)
            val local = container.pinRepository.localFile(accountId, entry.path.toString())
            if (pin != null && local != null) {
                container.openFileBus.emit(
                    OpenFileRequest(local, entry.mimeType, action, forceExternal = forceExternal),
                )
                if (action == OpenFileAction.EDIT) {
                    container.pinRepository.markQueued(accountId, pin.id)
                    container.syncScheduler.enqueuePin(
                        accountId = accountId,
                        pinId = pin.id,
                        mode = io.github.mgarmash.filex.sync.RunMode.MANUAL,
                        expedited = false,
                        delayMillis = 10_000,
                        replaceWhenIdle = true,
                    )
                }
            } else if (state.refreshError == RefreshError.OFFLINE || state.offlineOnly) {
                snackbarHostState.showSnackbar(notAvailableOfflineMessage)
            } else {
                askNotificationPermission()
                container.transferRepository.enqueueDownload(
                    accountId,
                    entry,
                    when {
                        action == OpenFileAction.SHARE -> TransferPurpose.SHARE
                        forceExternal -> TransferPurpose.OPEN_EXTERNAL
                        else -> TransferPurpose.OPEN
                    },
                )
                snackbarHostState.showSnackbar(transferEnqueuedMessage)
            }
        }
    }

    fun favoriteEntry(entry: RemoteEntry) {
        scope.launch {
            when (container.pinRepository.favorite(accountId, entry)) {
                is FavoriteResult.Favorited -> snackbarHostState.showSnackbar(addedFavoriteMessage)
                is FavoriteResult.AlreadyFavorite -> snackbarHostState.showSnackbar(alreadyFavoriteMessage)
                is FavoriteResult.Error -> snackbarHostState.showSnackbar(favoriteErrorMessage)
            }
        }
    }

    fun unpinEntry(entry: RemoteEntry, discard: Boolean = false) {
        val pin = exactPin(entry) ?: return
        scope.launch {
            if (pin.offlineEnabled) container.syncScheduler.cancelPin(accountId, pin.id)
            when (val result = container.pinRepository.unpin(accountId, pin.id, discard)) {
                UnpinResult.Removed -> {
                    detailsEntry = null
                    snackbarHostState.showSnackbar(removedFavoriteMessage)
                }
                is UnpinResult.NeedsDecision -> unpinDecision = Triple(entry, result, false)
                UnpinResult.Missing, is UnpinResult.Error -> snackbarHostState.showSnackbar(favoriteErrorMessage)
            }
        }
    }

    fun toggleFavorite(entry: RemoteEntry) {
        if (exactPin(entry) == null) favoriteEntry(entry) else unpinEntry(entry)
    }

    fun setOffline(entry: RemoteEntry, enabled: Boolean, discard: Boolean = false) {
        scope.launch {
            if (enabled) {
                when (val result = container.pinRepository.pin(accountId, entry)) {
                    is PinResult.Pinned -> {
                        result.absorbedPinIds.forEach { container.syncScheduler.cancelPin(accountId, it) }
                        container.syncScheduler.enqueuePin(
                            accountId,
                            result.pinId,
                            io.github.mgarmash.filex.sync.RunMode.MANUAL,
                            expedited = true,
                            replaceWhenIdle = true,
                        )
                        snackbarHostState.showSnackbar(offlineEnabledMessage)
                    }
                    is PinResult.AlreadyPinned -> snackbarHostState.showSnackbar(offlineEnabledMessage)
                    is PinResult.CoveredByParent -> snackbarHostState.showSnackbar(
                        resources.getString(R.string.available_via_parent_format, result.parentPath),
                    )
                    is PinResult.Error -> snackbarHostState.showSnackbar(favoriteErrorMessage)
                }
            } else {
                val pin = exactPin(entry)?.takeIf { it.offlineEnabled } ?: return@launch
                container.syncScheduler.cancelPin(accountId, pin.id)
                when (val result = container.pinRepository.disableOffline(accountId, pin.id, discard)) {
                    UnpinResult.Removed -> snackbarHostState.showSnackbar(offlineDisabledMessage)
                    is UnpinResult.NeedsDecision -> unpinDecision = Triple(entry, result, true)
                    UnpinResult.Missing, is UnpinResult.Error -> snackbarHostState.showSnackbar(favoriteErrorMessage)
                }
            }
        }
    }

    LaunchedEffect(initialSelectedPath, state.entries, state.loaded) {
        val selected = initialSelectedPath ?: return@LaunchedEffect
        if (consumedSelectedPath) return@LaunchedEffect
        val match = state.entries.firstOrNull { it.path.toString() == selected }
        if (match != null) {
            detailsEntry = match
            consumedSelectedPath = true
        } else if (state.loaded && state.hasCache && !state.refreshing) {
            consumedSelectedPath = true
        }
    }

    LaunchedEffect(initialTrashPath, serverBaseUrl) {
        val trashPath = initialTrashPath ?: return@LaunchedEffect
        val baseUrl = serverBaseUrl ?: return@LaunchedEffect
        if (handledTrashPath == trashPath) return@LaunchedEffect
        handledTrashPath = trashPath
        val result = snackbarHostState.showSnackbar(
            message = trashMessage,
            actionLabel = openInBrowserLabel,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            uriHandler.openUri(trashBrowserUrl(baseUrl, trashPath))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                BrowseEvent.FolderCreated -> folderCreatedMessage
                BrowseEvent.EntryDeleted -> deletedMessage
                is BrowseEvent.ActionFailed -> actionFailedMessage
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    fun viewEntry(entry: RemoteEntry) {
        if (MediaPlaybackRouting.supportsInAppPlayback(entry.path.name, entry.mimeType)) {
            onOpenMedia(entry)
        } else {
            openPinnedOrRemote(entry, OpenFileAction.VIEW)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            FolderTopBar(
                path = path,
                sort = state.sort,
                onSortChange = viewModel::setSort,
                onOpenFolder = onOpenFolder,
                onBack = onBack,
            )
        },
        floatingActionButton = {
            if (state.hasCache && !state.readOnly) {
                FolderActionsFab(
                    onCreateFolder = { newFolderVisible = true },
                    onUploadFiles = { uploadLauncher.launch(arrayOf("*/*")) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        FolderBrowseContent(
            state = state,
            availability = state.availability,
            downloadProgress = downloadProgress,
            serverBaseUrl = serverBaseUrl,
            accountId = accountId,
            imageLoader = container.imageLoader,
            onRefresh = viewModel::refresh,
            onOpenFolder = onOpenFolder,
            onOpenFile = ::viewEntry,
            onShowDetails = { detailsEntry = it },
            onShowActions = { actionsEntry = it },
            onToggleFavorite = ::toggleFavorite,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            onSyncPin = { pinId ->
                scope.launch {
                    if (pins.firstOrNull { it.id == pinId }?.status != PinStatus.SYNCING) {
                        container.pinRepository.markQueued(accountId, pinId)
                    }
                    container.syncScheduler.enqueuePin(
                        accountId = accountId,
                        pinId = pinId,
                        mode = io.github.mgarmash.filex.sync.RunMode.MANUAL,
                        expedited = true,
                        replaceWhenIdle = true,
                    )
                }
            },
        )
    }

    actionsEntry?.let { entry ->
        ModalBottomSheet(onDismissRequest = { actionsEntry = null }) {
            EntryActionsContent(
                entry = entry,
                favorite = exactPin(entry) != null,
                onToggleFavorite = {
                    actionsEntry = null
                    toggleFavorite(entry)
                },
                onShowDetails = {
                    actionsEntry = null
                    detailsEntry = entry
                },
            )
        }
    }

    detailsEntry?.let { entry ->
        val exact = exactPin(entry)
        val covering = coveringPin(entry)
        val coveredByParentPath = if (exact?.offlineEnabled == true) null else covering?.remotePath
        ModalBottomSheet(onDismissRequest = { detailsEntry = null }) {
            FileDetailsContent(
                entry = entry,
                readOnly = state.readOnly,
                onOpen = { openPinnedOrRemote(entry, OpenFileAction.VIEW, forceExternal = true) },
                onEdit = { openPinnedOrRemote(entry, OpenFileAction.EDIT) },
                onShareContent = { openPinnedOrRemote(entry, OpenFileAction.SHARE) },
                onSave = {
                    detailsEntry = null
                    saveAsEntry = entry
                    saveAsLauncher.launch(entry.path.name)
                },
                onDelete = {
                    deleteCandidate = entry
                },
                onShareLink = {
                    detailsEntry = null
                    shareCreateError = null
                    shareEntry = entry
                },
                exactPin = exact != null,
                offlineEnabled = exact?.offlineEnabled == true,
                coveredOffline = covering != null,
                coveredByParentPath = coveredByParentPath,
                onPin = { favoriteEntry(entry) },
                onUnpin = { unpinEntry(entry) },
                onOfflineToggle = { enabled -> setOffline(entry, enabled) },
            )
        }
    }

    unpinDecision?.let { (entry, decision, disableOnly) ->
        UnpinDecisionDialog(
            decision = decision,
            onDismiss = { unpinDecision = null },
            onSyncNow = {
                unpinDecision = null
                exactPin(entry)?.let { pin ->
                    scope.launch {
                        container.syncScheduler.enqueuePin(
                            accountId,
                            pin.id,
                            io.github.mgarmash.filex.sync.RunMode.MANUAL,
                            expedited = true,
                            replaceWhenIdle = true,
                        )
                    }
                }
            },
            onDiscard = {
                unpinDecision = null
                if (disableOnly) {
                    setOffline(entry, enabled = false, discard = true)
                } else {
                    unpinEntry(entry, discard = true)
                }
            },
        )
    }

    shareEntry?.let { entry ->
        ShareLinkCreateDialog(
            serverMaxTtlDays = serverInfo?.shareMaxTtlDays,
            busy = shareCreateBusy,
            error = shareCreateError,
            onDismiss = {
                shareEntry = null
                shareCreateError = null
            },
            onCreate = { options ->
                if (!shareCreateBusy) {
                    shareCreateBusy = true
                    shareCreateError = null
                    scope.launch {
                        val result = container.shareRepository.create(accountId, entry.path, options)
                        shareCreateBusy = false
                        when (result) {
                            is ShareCreateResult.Success -> {
                                shareEntry = null
                                createdShare = result.share
                            }
                            is ShareCreateResult.Failure -> {
                                shareCreateError = result.error
                            }
                        }
                    }
                }
            },
        )
    }

    uploadCollision?.let { current ->
        AlertDialog(
            onDismissRequest = {
                uploadCollision = null
                current.answer.complete(UploadCollisionDecision.CANCEL)
            },
            title = { Text(stringResource(R.string.file_exists_title)) },
            text = { Text(stringResource(R.string.file_exists_message, current.upload.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    uploadCollision = null
                    current.answer.complete(UploadCollisionDecision.REPLACE)
                }) { Text(stringResource(R.string.replace)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        uploadCollision = null
                        current.answer.complete(UploadCollisionDecision.KEEP_BOTH)
                    }) { Text(stringResource(R.string.keep_both)) }
                    TextButton(onClick = {
                        uploadCollision = null
                        current.answer.complete(UploadCollisionDecision.CANCEL)
                    }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }

    createdShare?.let { share ->
        CreatedShareSheet(
            share = share,
            onDismiss = { createdShare = null },
        )
    }

    deleteCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { if (!state.actionInProgress) deleteCandidate = null },
            title = { Text(stringResource(R.string.delete_confirm_title, entry.path.name)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteCandidate = null
                        detailsEntry = null
                        viewModel.delete(entry)
                    },
                    enabled = !state.actionInProgress,
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteCandidate = null },
                    enabled = !state.actionInProgress,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (newFolderVisible) {
        NewFolderDialog(
            busy = state.actionInProgress,
            onDismiss = { newFolderVisible = false },
            onCreate = { name ->
                newFolderVisible = false
                viewModel.createFolder(name)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoragesContent(
    state: BrowseUiState,
    onRefresh: () -> Unit,
    onOpenStorage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.nav_files)) },
        )
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                isInitialLoading(state) -> LoadingState()
                state.entries.isEmpty() && state.refreshError != null && !state.hasCache -> {
                    BrowseErrorState(error = state.refreshError, onRetry = onRefresh)
                }
                state.entries.isEmpty() -> EmptyBrowseState(
                    title = stringResource(R.string.storages_empty_title),
                    body = stringResource(R.string.storages_empty_body),
                    error = state.refreshError,
                    fetchedAt = state.fetchedAt,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    state.refreshError?.let { error ->
                        item(key = "refresh-warning") {
                            RefreshWarningBanner(error = error, fetchedAt = state.fetchedAt)
                        }
                    }
                    items(
                        items = state.entries,
                        key = { entry -> entry.path.toString() },
                    ) { entry ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = entry.path.storage,
                                    maxLines = 1,
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                            },
                            leadingContent = {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            },
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .clickable(
                                    onClickLabel = stringResource(R.string.open),
                                    role = Role.Button,
                                ) { onOpenStorage(entry.path.toString()) }
                                .testTag("storage-row-${entry.path.storage}"),
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderBrowseContent(
    state: BrowseUiState,
    serverBaseUrl: String?,
    accountId: AccountId,
    imageLoader: ImageLoader,
    onRefresh: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenFile: (RemoteEntry) -> Unit,
    onShowDetails: (RemoteEntry) -> Unit,
    onShowActions: (RemoteEntry) -> Unit = onShowDetails,
    onToggleFavorite: (RemoteEntry) -> Unit = {},
    modifier: Modifier = Modifier,
    availability: Map<String, PinBadgeState> = emptyMap(),
    downloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    onSyncPin: (Long) -> Unit = {},
) {
    val sortedEntries = remember(state.entries, state.sort) {
        sortBrowseEntries(state.entries, state.sort)
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            isInitialLoading(state) -> LoadingState()
            sortedEntries.isEmpty() && state.refreshError != null && !state.hasCache -> {
                BrowseErrorState(error = state.refreshError, onRetry = onRefresh)
            }
            sortedEntries.isEmpty() -> EmptyBrowseState(
                title = stringResource(R.string.folder_empty_title),
                body = stringResource(R.string.folder_empty_body),
                error = state.refreshError,
                fetchedAt = state.fetchedAt,
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                state.refreshError?.let { error ->
                    item(key = "refresh-warning") {
                        RefreshWarningBanner(error = error, fetchedAt = state.fetchedAt)
                    }
                }
                items(
                    items = sortedEntries,
                    key = { entry -> entry.path.toString() },
                ) { entry ->
                    BrowseEntryRow(
                        entry = entry,
                        serverBaseUrl = serverBaseUrl,
                        accountId = accountId,
                        imageLoader = imageLoader,
                        onClick = {
                            when (entry.type) {
                                EntryType.DIR -> onOpenFolder(entry.path.toString())
                                EntryType.FILE -> onOpenFile(entry)
                            }
                        },
                        onShowDetails = { onShowDetails(entry) },
                        onShowActions = { onShowActions(entry) },
                        onToggleFavorite = { onToggleFavorite(entry) },
                        badge = availability[entry.path.toString()] ?: PinBadgeState(Availability.ONLINE),
                        downloadProgress = downloadProgress[entry.path.toString()],
                        offlineMode = state.refreshError == RefreshError.OFFLINE || state.offlineOnly,
                        serverUnreachable = state.refreshError == RefreshError.OFFLINE ||
                            state.refreshError == RefreshError.SERVER ||
                            state.offlineOnly ||
                            !state.networkAvailable,
                        onSyncPin = onSyncPin,
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun BrowseEntryRow(
    entry: RemoteEntry,
    serverBaseUrl: String?,
    accountId: AccountId,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onShowDetails: () -> Unit,
    onShowActions: () -> Unit = onShowDetails,
    onToggleFavorite: () -> Unit = {},
    badge: PinBadgeState = PinBadgeState(Availability.ONLINE),
    downloadProgress: Pair<Long, Long>? = null,
    offlineMode: Boolean = false,
    serverUnreachable: Boolean = false,
    onSyncPin: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val sizeText = when (entry.type) {
        EntryType.DIR -> "—"
        EntryType.FILE -> Formatter.formatShortFileSize(context, entry.size)
    }
    val modifiedText = formatListTime(context, entry.lastModified)
    val supporting = listOf(sizeText, modifiedText)
        .filter { it.isNotEmpty() }
        .joinToString(" • ")
    val unavailableOffline = offlineMode && badge.availability == Availability.ONLINE

    ListItem(
        headlineContent = {
            Text(
                text = entry.path.name,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        },
        supportingContent = {
            Column {
                if (supporting.isNotEmpty()) {
                    Text(text = supporting, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                downloadProgress?.let { (bytesDone, size) ->
                    val progressModifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                    if (bytesDone <= 0L || size <= 0L) {
                        LinearProgressIndicator(modifier = progressModifier)
                    } else {
                        LinearProgressIndicator(
                            progress = { (bytesDone.toFloat() / size).coerceIn(0f, 1f) },
                            modifier = progressModifier,
                        )
                    }
                }
            }
        },
        leadingContent = {
            EntryThumbnail(
                entry = entry,
                serverBaseUrl = serverBaseUrl,
                accountId = accountId,
                imageLoader = imageLoader,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite-toggle-${entry.path}"),
                ) {
                    Icon(
                        imageVector = if (badge.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = stringResource(
                            if (badge.favorite) R.string.remove_from_favorites else R.string.add_to_favorites,
                        ),
                        tint = if (badge.favorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val pinId = badge.pinId
                if (pinId != null) {
                    IconButton(
                        onClick = { onSyncPin(pinId) },
                        modifier = Modifier.testTag("pin-badge-sync-${entry.path}"),
                    ) {
                        PinBadgeIcon(
                            badge = badge,
                            serverUnreachable = serverUnreachable,
                        )
                    }
                } else {
                    PinBadgeIcon(
                        badge = badge,
                        serverUnreachable = serverUnreachable,
                    )
                }
                IconButton(
                    onClick = onShowDetails,
                    modifier = Modifier.testTag("entry-details-${entry.path}"),
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.details_for_format, entry.path.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        modifier = Modifier
            .alpha(if (unavailableOffline) 0.45f else 1f)
            .semantics(mergeDescendants = true) {}
            .combinedClickable(
                onClickLabel = stringResource(R.string.open),
                role = Role.Button,
                onClick = onClick,
                onLongClick = onShowActions,
            )
            .testTag("browse-row-${entry.path}"),
    )
}

@Composable
private fun EntryThumbnail(
    entry: RemoteEntry,
    serverBaseUrl: String?,
    accountId: AccountId,
    imageLoader: ImageLoader,
) {
    val icon = browseEntryIcon(entry)
    val model = thumbnailUrl(serverBaseUrl, entry.thumbUrl, accountId)
    if (entry.type == EntryType.FILE && model != null) {
        val placeholder = rememberVectorPainter(icon)
        AsyncImage(
            model = model,
            imageLoader = imageLoader,
            contentDescription = null,
            placeholder = placeholder,
            fallback = placeholder,
            error = placeholder,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (entry.type == EntryType.DIR) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun RefreshWarningBanner(error: RefreshError, fetchedAt: Long?) {
    val context = LocalContext.current
    val updated = fetchedAt?.let { formatListTime(context, it) }
        ?.takeUnless { it.isEmpty() }
        ?: stringResource(R.string.unknown_time)
    val text = when (error) {
        RefreshError.OFFLINE -> stringResource(R.string.offline_banner, updated)
        else -> stringResource(R.string.refresh_error_banner, updated)
    }
    Surface(
        color = if (error == RefreshError.OFFLINE) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = if (error == RefreshError.OFFLINE) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun LoadingState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun BrowseErrorState(error: RefreshError?, onRetry: () -> Unit) {
    val title = when (error) {
        RefreshError.OFFLINE -> stringResource(R.string.error_offline_title)
        RefreshError.NOT_FOUND -> stringResource(R.string.error_not_found_title)
        RefreshError.FORBIDDEN -> stringResource(R.string.error_forbidden_title)
        RefreshError.SERVER, null -> stringResource(R.string.error_server_title)
    }
    val body = when (error) {
        RefreshError.OFFLINE -> stringResource(R.string.error_offline_body)
        RefreshError.NOT_FOUND -> stringResource(R.string.error_not_found_body)
        RefreshError.FORBIDDEN -> stringResource(R.string.error_forbidden_body)
        RefreshError.SERVER, null -> stringResource(R.string.error_server_body)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = if (error == RefreshError.OFFLINE) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(
            onClick = onRetry,
            modifier = Modifier
                .padding(top = 20.dp)
                .testTag("browse-retry-button"),
        ) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun EmptyBrowseState(
    title: String,
    body: String,
    error: RefreshError?,
    fetchedAt: Long?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        error?.let {
            RefreshWarningBanner(error = it, fetchedAt = fetchedAt)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderTopBar(
    path: String,
    sort: BrowseSort,
    onSortChange: (BrowseSort) -> Unit,
    onOpenFolder: (String) -> Unit,
    onBack: () -> Unit,
) {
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
            BreadcrumbRow(path = path, onOpenFolder = onOpenFolder)
        },
        actions = {
            SortMenu(sort = sort, onSortChange = onSortChange)
        },
    )
}

@Composable
private fun BreadcrumbRow(path: String, onOpenFolder: (String) -> Unit) {
    val crumbs = remember(path) { browseCrumbs(path) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        crumbs.forEachIndexed { index, crumb ->
            if (index > 0) {
                Text(
                    text = "/",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
            val selected = index == crumbs.lastIndex
            Surface(
                shape = RoundedCornerShape(50),
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clickable(
                            onClickLabel = stringResource(R.string.open),
                            role = Role.Button,
                        ) { onOpenFolder(crumb.path) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = crumb.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
            }
        }
    }
}

private data class BrowseCrumb(val label: String, val path: String)

private fun browseCrumbs(path: String): List<BrowseCrumb> {
    val remote = runCatching { RemotePath.parse(path) }.getOrNull()
        ?: return listOf(BrowseCrumb(path, path))
    val crumbs = mutableListOf(BrowseCrumb(remote.storage, RemotePath(remote.storage, "").toString()))
    var rel = ""
    if (remote.rel.isNotEmpty()) {
        for (segment in remote.rel.split('/')) {
            rel = if (rel.isEmpty()) segment else "$rel/$segment"
            crumbs += BrowseCrumb(segment, RemotePath(remote.storage, rel).toString())
        }
    }
    return crumbs
}

@Composable
private fun SortMenu(sort: BrowseSort, onSortChange: (BrowseSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("sort-button"),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Sort,
                contentDescription = stringResource(R.string.sort),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            SortMenuItem(
                label = stringResource(R.string.sort_name_ascending),
                selected = sort == BrowseSort(BrowseSortField.NAME, BrowseSortDirection.ASCENDING),
                testTag = "sort-name-ascending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.NAME, BrowseSortDirection.ASCENDING))
                    expanded = false
                },
            )
            SortMenuItem(
                label = stringResource(R.string.sort_name_descending),
                selected = sort == BrowseSort(BrowseSortField.NAME, BrowseSortDirection.DESCENDING),
                testTag = "sort-name-descending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.NAME, BrowseSortDirection.DESCENDING))
                    expanded = false
                },
            )
            SortMenuItem(
                label = stringResource(R.string.sort_modified_newest),
                selected = sort == BrowseSort(BrowseSortField.MODIFIED, BrowseSortDirection.DESCENDING),
                testTag = "sort-modified-descending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.MODIFIED, BrowseSortDirection.DESCENDING))
                    expanded = false
                },
            )
            SortMenuItem(
                label = stringResource(R.string.sort_modified_oldest),
                selected = sort == BrowseSort(BrowseSortField.MODIFIED, BrowseSortDirection.ASCENDING),
                testTag = "sort-modified-ascending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.MODIFIED, BrowseSortDirection.ASCENDING))
                    expanded = false
                },
            )
            SortMenuItem(
                label = stringResource(R.string.sort_size_largest),
                selected = sort == BrowseSort(BrowseSortField.SIZE, BrowseSortDirection.DESCENDING),
                testTag = "sort-size-descending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.SIZE, BrowseSortDirection.DESCENDING))
                    expanded = false
                },
            )
            SortMenuItem(
                label = stringResource(R.string.sort_size_smallest),
                selected = sort == BrowseSort(BrowseSortField.SIZE, BrowseSortDirection.ASCENDING),
                testTag = "sort-size-ascending",
                onClick = {
                    onSortChange(BrowseSort(BrowseSortField.SIZE, BrowseSortDirection.ASCENDING))
                    expanded = false
                },
            )
        }
    }
}

@Composable
private fun SortMenuItem(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null)
            }
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
    )
}

@Composable
private fun FolderActionsFab(onCreateFolder: () -> Unit, onUploadFiles: () -> Unit) {
    var menuVisible by remember { mutableStateOf(false) }
    Box {
        FloatingActionButton(
            onClick = { menuVisible = true },
            modifier = Modifier.testTag("new-folder-fab"),
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = stringResource(R.string.folder_actions),
            )
        }
        DropdownMenu(
            expanded = menuVisible,
            onDismissRequest = { menuVisible = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.upload_files)) },
                onClick = {
                    menuVisible = false
                    onUploadFiles()
                },
                modifier = Modifier.testTag("upload-files-menu-item"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.new_folder)) },
                onClick = {
                    menuVisible = false
                    onCreateFolder()
                },
                modifier = Modifier.testTag("new-folder-menu-item"),
            )
        }
    }
}

@Composable
private fun NewFolderDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.new_folder)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.folder_name_label)) },
                    singleLine = true,
                    isError = invalid,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new-folder-name-field"),
                )
                if (invalid) {
                    Text(
                        text = stringResource(R.string.invalid_folder_name),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (io.github.mgarmash.filex.data.repo.BrowseRepository.isValidNewFolderName(name)) {
                        onCreate(name)
                    } else {
                        invalid = true
                    }
                },
                enabled = !busy,
                modifier = Modifier.testTag("create-folder-button"),
            ) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun EntryActionsContent(
    entry: RemoteEntry,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onShowDetails: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        Text(
            entry.path.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        ListItem(
            headlineContent = {
                Text(stringResource(if (favorite) R.string.remove_from_favorites else R.string.add_to_favorites))
            },
            leadingContent = {
                Icon(
                    Icons.Default.Star,
                    contentDescription = null,
                    tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            modifier = Modifier
                .clickable(onClick = onToggleFavorite)
                .testTag("entry-action-favorite"),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.details)) },
            modifier = Modifier
                .clickable(onClick = onShowDetails)
                .testTag("entry-action-details"),
        )
    }
}

@Composable
private fun FileDetailsContent(
    entry: RemoteEntry,
    readOnly: Boolean,
    exactPin: Boolean,
    offlineEnabled: Boolean,
    coveredOffline: Boolean,
    coveredByParentPath: String?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onShareContent: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onShareLink: () -> Unit,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    onOfflineToggle: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
    ) {
        Text(
            text = entry.path.name,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        DetailRow(
            label = stringResource(R.string.full_path_label),
            value = entry.path.toString(),
            copyable = true,
        )
        DetailRow(
            label = stringResource(R.string.size_label),
            value = pluralStringResource(
                R.plurals.size_exact_format,
                entry.size.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                NumberFormat.getInstance().format(entry.size),
                Formatter.formatShortFileSize(context, entry.size),
            ),
        )
        DetailRow(
            label = stringResource(R.string.modified_label),
            value = formatDetailTime(entry.lastModified).ifEmpty {
                stringResource(R.string.unknown)
            },
        )
        DetailRow(
            label = stringResource(R.string.type_label),
            value = entry.mimeType ?: stringResource(
                if (entry.type == EntryType.DIR) R.string.folder_type else R.string.file_type,
            ),
        )
        DetailRow(
            label = stringResource(R.string.node_id_label),
            value = if (entry.nodeId == 0L) "—" else entry.nodeId.toString(),
        )

        Text(
            text = stringResource(R.string.actions_label),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
        )
        ActionButtonRow(
            firstLabel = stringResource(R.string.open_in_another_app),
            secondLabel = stringResource(R.string.share_file),
            firstEnabled = entry.type == EntryType.FILE,
            secondEnabled = entry.type == EntryType.FILE,
            firstOnClick = onOpen,
            secondOnClick = onShareContent,
            secondTestTag = "details-share-content-button",
        )
        ActionButtonRow(
            firstLabel = stringResource(R.string.save_to_device),
            secondLabel = stringResource(R.string.share_link),
            firstEnabled = entry.type == EntryType.FILE,
            firstOnClick = onSave,
            secondEnabled = true,
            secondOnClick = onShareLink,
            secondTestTag = "details-share-link-button",
        )
        ActionButtonRow(
            firstLabel = stringResource(
                if (exactPin) R.string.remove_from_favorites else R.string.add_to_favorites,
            ),
            firstEnabled = true,
            firstOnClick = if (exactPin) onUnpin else onPin,
            firstTestTag = "details-pin-button",
        )
        val offlineSyncLabel = stringResource(R.string.offline_sync)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text(
                offlineSyncLabel,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = offlineEnabled || coveredByParentPath != null,
                enabled = coveredByParentPath == null,
                onCheckedChange = onOfflineToggle,
                modifier = Modifier
                    .semantics { contentDescription = offlineSyncLabel }
                    .testTag("details-offline-toggle"),
            )
        }
        coveredByParentPath?.let { parentPath ->
            Text(
                stringResource(R.string.available_via_parent_format, parentPath),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (coveredOffline && entry.type == EntryType.FILE) {
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("details-edit-button"),
            ) {
                Text(stringResource(R.string.open_for_editing))
            }
        }
        if (!readOnly) {
            Button(
                onClick = onDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("details-delete-button"),
            ) {
                Text(stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun ActionButtonRow(
    firstLabel: String,
    secondLabel: String? = null,
    firstEnabled: Boolean = false,
    secondEnabled: Boolean = false,
    firstOnClick: () -> Unit = {},
    secondOnClick: () -> Unit = {},
    firstTestTag: String? = null,
    secondTestTag: String? = null,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        OutlinedButton(
            onClick = firstOnClick,
            enabled = firstEnabled,
            modifier = Modifier
                .weight(1f)
                .then(if (firstTestTag == null) Modifier else Modifier.testTag(firstTestTag)),
        ) {
            Text(firstLabel)
        }
        if (secondLabel != null) {
            OutlinedButton(
                onClick = secondOnClick,
                enabled = secondEnabled,
                modifier = Modifier
                    .weight(1f)
                    .then(if (secondTestTag == null) Modifier else Modifier.testTag(secondTestTag)),
            ) {
                Text(secondLabel)
            }
        }
    }
}

private data class PendingUpload(val uri: Uri, val displayName: String)

private data class PendingUploadCollision(
    val upload: PendingUpload,
    val existing: RemoteEntry,
    val answer: CompletableDeferred<UploadCollisionDecision>,
)

private suspend fun enqueueUploadsWithCollisions(
    context: Context,
    repository: TransferRepository,
    accountId: AccountId,
    dir: RemotePath,
    entries: List<RemoteEntry>,
    uris: List<Uri>,
    onCollision: (PendingUploadCollision) -> Unit,
    clearCollision: () -> Unit,
) {
    val queuedNames = entries.filter { it.type == EntryType.FILE }.map { it.path.name }.toMutableSet()
    for (uri in uris) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val originalName = context.displayNameForUpload(uri)
        val existing = entries.firstOrNull { it.type == EntryType.FILE && it.path.name == originalName }
        var displayName = originalName
        if (existing == null && displayName in queuedNames) {
            var index = 2
            var candidate = TransferRepository.numberedCopyName(originalName, index)
            while (candidate in queuedNames) {
                index++
                candidate = TransferRepository.numberedCopyName(originalName, index)
            }
            displayName = candidate
        }
        var decision = UploadCollisionDecision.KEEP_BOTH
        var replacedSignature: String? = null
        if (existing != null) {
            val answer = CompletableDeferred<UploadCollisionDecision>()
            onCollision(PendingUploadCollision(PendingUpload(uri, originalName), existing, answer))
            decision = answer.await()
            clearCollision()
            when (decision) {
                UploadCollisionDecision.CANCEL -> continue
                UploadCollisionDecision.REPLACE -> {
                    replacedSignature = TransferRepository.remoteSignature(existing.size, existing.lastModified)
                }
                UploadCollisionDecision.KEEP_BOTH -> {
                    var index = 2
                    var candidate = TransferRepository.numberedCopyName(originalName, index)
                    while (candidate in queuedNames) {
                        index++
                        candidate = TransferRepository.numberedCopyName(originalName, index)
                    }
                    displayName = candidate
                }
            }
        }
        repository.enqueueUpload(
            accountId = accountId,
            dir = dir,
            uri = uri,
            displayName = displayName,
            decision = decision,
            replacedSignature = replacedSignature,
        )
        queuedNames += displayName
    }
}

private fun Context.displayNameForUpload(uri: Uri): String {
    val queried = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getString(index) else null
        }
    }.getOrNull()
    return queried?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." && !it.contains('/') }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." && !it.contains('/') }
        ?: getString(R.string.default_shared_file_name)
}

@Composable
private fun DetailRow(label: String, value: String, copyable: Boolean = false) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (copyable) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            } else {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (copyable) {
            IconButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText(label, value))
                    copied = true
                },
                modifier = Modifier.testTag("copy-path-button"),
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = stringResource(
                        if (copied) R.string.path_copied else R.string.copy_path,
                    ),
                )
            }
        }
    }
}

private fun isInitialLoading(state: BrowseUiState): Boolean =
    !state.loaded || (state.entries.isEmpty() && !state.hasCache && state.refreshError == null)

private fun browseEntryIcon(entry: RemoteEntry): ImageVector {
    if (entry.type == EntryType.DIR) return Icons.Default.Folder
    return fileTypeIcon(OpenFileMimeTypes.family(entry.path.name, entry.mimeType))
}

private fun formatDetailTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
}

internal fun formatListTime(context: Context, timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val now = System.currentTimeMillis()
    return if (abs(now - timestamp) < DateUtils.WEEK_IN_MILLIS) {
        DateUtils.getRelativeTimeSpanString(
            timestamp,
            now,
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
    } else {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))
    }
}

internal fun trashBrowserUrl(serverBaseUrl: String, trashPath: String): String =
    "${serverBaseUrl.trimEnd('/')}/drive/explore?select=${Uri.encode(trashPath)}#.trash"
