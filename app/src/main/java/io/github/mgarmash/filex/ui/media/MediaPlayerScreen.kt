@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.RemoteEntryRow
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.open.FileTypeFamily
import io.github.mgarmash.filex.open.MediaPlaybackChoice
import io.github.mgarmash.filex.open.MediaPlaybackRouting
import io.github.mgarmash.filex.open.OpenFileIntents
import io.github.mgarmash.filex.ui.offline.isNetworkAvailable
import io.github.mgarmash.filex.ui.offline.networkAvailableFlow
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MediaPlayerRoute(
    container: AppContainer,
    accountId: AccountId,
    path: String,
    mimeType: String?,
    size: Long,
    lastModified: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var reloadTick by remember { mutableIntStateOf(0) }
    val networkFlow = remember(context) { networkAvailableFlow(context) }
    val networkAvailable by networkFlow.collectAsStateWithLifecycle(initialValue = isNetworkAvailable(context))
    val choice by produceState<MediaPlaybackChoice?>(
        initialValue = null,
        accountId,
        path,
        mimeType,
        networkAvailable,
        reloadTick,
    ) {
        val remote = runCatching { RemotePath.parse(path) }.getOrNull()
        if (remote == null || remote.isRoot) {
            value = MediaPlaybackChoice.Unsupported
        } else {
            val cached = runCatching { container.database.remoteEntryDao().get(accountId, path) }.getOrNull()
            val effectiveMimeType = mimeType ?: cached?.mime
            val local = runCatching { container.pinRepository.localFile(accountId, path) }.getOrNull()
            val serverUrl = runCatching { container.database.accountDao().get(accountId)?.serverUrl }.getOrNull()
            value = MediaPlaybackRouting.choosePlayback(
                path = remote,
                mimeType = effectiveMimeType,
                localFilePath = local?.takeIf { it.isFile }?.absolutePath,
                serverUrl = serverUrl,
                networkAvailable = networkAvailable,
            )
        }
    }

    val transferEnqueuedMessage = stringResource(R.string.transfer_enqueued)
    val actionFailedMessage = stringResource(R.string.action_failed)
    var externalActionBusy by remember { mutableStateOf(false) }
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

    fun openExternally(action: OpenFileAction) {
        if (externalActionBusy) return
        val remote = runCatching { RemotePath.parse(path) }.getOrNull() ?: return
        externalActionBusy = true
        scope.launch {
            try {
                val local = container.pinRepository.localFile(accountId, path)
                if (local != null) {
                    val effectiveMimeType = mimeType ?: container.database.remoteEntryDao().get(accountId, path)?.mime
                    context.startActivity(
                        OpenFileIntents.activityIntent(
                            context,
                            OpenFileRequest(
                                file = local,
                                mimeType = effectiveMimeType,
                                action = action,
                                forceExternal = action == OpenFileAction.VIEW,
                            ),
                        ),
                    )
                    return@launch
                }
                val entry = mediaEntryForDownload(
                    row = container.database.remoteEntryDao().get(accountId, path),
                    remote = remote,
                    mimeType = mimeType,
                    size = size,
                    lastModified = lastModified,
                )
                askNotificationPermission()
                container.transferRepository.enqueueDownload(
                    accountId = accountId,
                    entry = entry,
                    purpose = if (action == OpenFileAction.SHARE) TransferPurpose.SHARE else TransferPurpose.OPEN_EXTERNAL,
                )
                snackbarHostState.showSnackbar(transferEnqueuedMessage)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                snackbarHostState.showSnackbar(actionFailedMessage)
            } finally {
                externalActionBusy = false
            }
        }
    }

    val fileName = remember(path) {
        runCatching { RemotePath.parse(path).name }.getOrDefault(path).ifEmpty { path }
    }
    var overflowOpen by remember { mutableStateOf(false) }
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
                        text = fileName,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { overflowOpen = true },
                            modifier = Modifier.testTag("media-overflow"),
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.media_actions),
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_in_another_app)) },
                                onClick = {
                                    overflowOpen = false
                                    openExternally(OpenFileAction.VIEW)
                                },
                                enabled = !externalActionBusy,
                                modifier = Modifier.testTag("media-open-external"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_file)) },
                                onClick = {
                                    overflowOpen = false
                                    openExternally(OpenFileAction.SHARE)
                                },
                                enabled = !externalActionBusy,
                                modifier = Modifier.testTag("media-share"),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when (val current = choice) {
            null -> MediaLoading(contentModifier)
            MediaPlaybackChoice.Unsupported -> MediaMessage(
                title = stringResource(R.string.media_unsupported_title),
                body = stringResource(R.string.media_unsupported_body),
                modifier = contentModifier,
            )
            MediaPlaybackChoice.Unavailable -> MediaMessage(
                title = stringResource(R.string.media_unavailable_title),
                body = stringResource(R.string.media_unavailable_body),
                actionLabel = stringResource(R.string.retry),
                onAction = { reloadTick++ },
                modifier = contentModifier,
            )
            is MediaPlaybackChoice.Ready -> MediaPlaybackSurface(
                container = container,
                accountId = accountId,
                choice = current,
                fileName = fileName,
                onOpenExternal = { openExternally(OpenFileAction.VIEW) },
                modifier = contentModifier,
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MediaPlaybackSurface(
    container: AppContainer,
    accountId: AccountId,
    choice: MediaPlaybackChoice.Ready,
    fileName: String,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var playbackFailed by remember(choice.uri) { mutableStateOf(false) }
    var resumePosition by rememberSaveable(choice.uri) { mutableStateOf(0L) }
    var resumePlayWhenReady by rememberSaveable(choice.uri) { mutableStateOf(true) }
    val player = remember(choice.uri) {
        val dataSourceFactory = DefaultDataSource.Factory(
            context,
            OkHttpDataSource.Factory(container.mediaPlaybackOkHttpClient(accountId)),
        )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        playbackFailed = true
                    }

                    override fun onEvents(player: Player, events: Player.Events) {
                        resumePosition = player.currentPosition.coerceAtLeast(0L)
                        resumePlayWhenReady = player.playWhenReady
                    }
                })
                setMediaItem(
                    MediaItem.Builder()
                        .setUri(choice.uri)
                        .setMimeType(choice.mimeType)
                        .build(),
                )
                seekTo(resumePosition)
                playWhenReady = resumePlayWhenReady
                prepare()
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(player) {
        while (true) {
            val position = player.currentPosition.coerceAtLeast(0L)
            if (abs(position - resumePosition) >= 750L) {
                resumePosition = position
            }
            if (player.playWhenReady != resumePlayWhenReady) {
                resumePlayWhenReady = player.playWhenReady
            }
            delay(500)
        }
    }

    DisposableEffect(player) {
        onDispose {
            player.pause()
            player.release()
        }
    }

    if (playbackFailed) {
        MediaMessage(
            title = stringResource(R.string.media_playback_error_title),
            body = stringResource(R.string.media_playback_error_body),
            actionLabel = stringResource(R.string.retry),
            onAction = {
                playbackFailed = false
                player.seekTo(resumePosition)
                player.prepare()
                player.playWhenReady = true
            },
            secondaryActionLabel = stringResource(R.string.open_in_another_app),
            onSecondaryAction = onOpenExternal,
            modifier = modifier,
        )
    } else when (choice.family) {
        FileTypeFamily.VIDEO -> VideoPlayerSurface(player = player, modifier = modifier)
        else -> AudioPlayerSurface(player = player, fileName = fileName, modifier = modifier)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerSurface(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                this.player = player
            }
        },
        update = { view -> view.player = player },
        modifier = modifier
            .background(Color.Black)
            .testTag("video-player"),
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AudioPlayerSurface(
    player: ExoPlayer,
    fileName: String,
    modifier: Modifier = Modifier,
) {
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var position by remember(player) { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var duration by remember(player) { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                isPlaying = player.isPlaying
                position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            delay(500)
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .testTag("audio-player"),
    ) {
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            Icons.Default.AudioFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(96.dp),
        )
        Text(
            text = fileName,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 16.dp),
        )
        Spacer(modifier = Modifier.weight(1f))
        val usableDuration = duration.takeIf { it > 0L }
        Slider(
            value = usableDuration?.let { (position.toFloat() / it.toFloat()).coerceIn(0f, 1f) } ?: 0f,
            onValueChange = { fraction ->
                usableDuration?.let { total ->
                    val target = (total * fraction).toLong()
                    player.seekTo(target)
                    position = target
                }
            },
            enabled = usableDuration != null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("audio-position-slider"),
        )
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(formatMediaTime(position), style = MaterialTheme.typography.labelMedium)
            Text(formatMediaTime(usableDuration ?: 0L), style = MaterialTheme.typography.labelMedium)
        }
        Spacer(modifier = Modifier.height(12.dp))
        IconButton(
            onClick = {
                if (player.isPlaying) player.pause() else player.play()
            },
            modifier = Modifier
                .size(72.dp)
                .testTag("audio-play-pause"),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun MediaLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.testTag("media-loading"))
    }
}

@Composable
private fun MediaMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Icon(
            Icons.Default.ErrorOutline,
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
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                modifier = Modifier
                    .padding(top = 20.dp)
                    .testTag("media-message-action"),
            ) {
                Text(actionLabel)
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            OutlinedButton(
                onClick = onSecondaryAction,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("media-message-secondary-action"),
            ) {
                Text(secondaryActionLabel)
            }
        }
    }
}

private fun mediaEntryForDownload(
    row: RemoteEntryRow?,
    remote: RemotePath,
    mimeType: String?,
    size: Long,
    lastModified: Long,
): RemoteEntry = RemoteEntry(
    path = remote,
    type = EntryType.FILE,
    size = row?.size ?: size,
    lastModified = row?.lastModified ?: lastModified,
    nodeId = row?.nodeId ?: 0L,
    mimeType = mimeType ?: row?.mime,
    thumbUrl = row?.thumbUrl,
)

internal fun formatMediaTime(positionMs: Long): String {
    if (positionMs <= 0L) return "0:00"
    val totalSeconds = positionMs / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    val minuteText = minutes.toString().padStart(2, '0')
    val secondText = seconds.toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:$minuteText:$secondText"
    } else {
        "${minutes.toString()}:$secondText"
    }
}
