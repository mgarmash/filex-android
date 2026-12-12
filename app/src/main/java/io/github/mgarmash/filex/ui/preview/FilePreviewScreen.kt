@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.preview

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mikepenz.markdown.compose.LazyMarkdownSuccess
import com.mikepenz.markdown.m3.Markdown
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.open.FilePreviewKind
import io.github.mgarmash.filex.open.OpenFileIntents
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File

@Composable
fun FilePreviewRoute(
    filePath: String,
    mimeType: String?,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val file = remember(filePath) { File(filePath) }
    val state by produceState<FilePreviewLoadState>(
        initialValue = FilePreviewLoadState.Loading,
        filePath,
        mimeType,
    ) {
        value = FilePreviewLoader.load(
            file = file,
            mimeType = mimeType,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
        )
    }

    FilePreviewScaffold(
        fileName = file.name,
        copyText = (state as? FilePreviewLoadState.Ready)?.text?.displayText,
        onBack = onBack,
        onOpenExternal = { openExternally(context, file, mimeType, OpenFileAction.VIEW) },
        onShare = { openExternally(context, file, mimeType, OpenFileAction.SHARE) },
        modifier = modifier,
    ) { contentModifier ->
        when (val current = state) {
            FilePreviewLoadState.Loading -> PreviewLoading(contentModifier)
            FilePreviewLoadState.Missing -> PreviewMessage(
                title = stringResource(R.string.preview_missing_title),
                body = stringResource(R.string.preview_missing_body),
                modifier = contentModifier,
            )
            FilePreviewLoadState.Unsupported -> PreviewMessage(
                title = stringResource(R.string.preview_unsupported_title),
                body = stringResource(R.string.preview_unsupported_body),
                modifier = contentModifier,
            )
            FilePreviewLoadState.ReadError -> PreviewMessage(
                title = stringResource(R.string.preview_read_error_title),
                body = stringResource(R.string.preview_read_error_body),
                modifier = contentModifier,
            )
            is FilePreviewLoadState.Ready -> {
                if (current.tooLarge) {
                    TooLargePreview(
                        state = current,
                        onOpenExternal = { openExternally(context, file, mimeType, OpenFileAction.VIEW) },
                        modifier = contentModifier,
                    )
                } else {
                    when (current.kind) {
                        FilePreviewKind.TEXT -> current.text?.let { text ->
                            TextPreviewContentView(
                                content = text,
                                modifier = contentModifier.testTag("text-preview"),
                            )
                        }
                        FilePreviewKind.MARKDOWN -> current.text?.let { text ->
                            MarkdownPreviewContent(
                                content = text,
                                modifier = contentModifier.testTag("markdown-preview"),
                            )
                        }
                        FilePreviewKind.IMAGE -> ImagePreviewContent(
                            file = file,
                            imageLoader = imageLoader,
                            modifier = contentModifier.testTag("image-preview"),
                        )
                        FilePreviewKind.PDF -> PdfFilePreview(
                            file = file,
                            onOpenExternal = { openExternally(context, file, mimeType, OpenFileAction.VIEW) },
                            modifier = contentModifier.testTag("pdf-preview"),
                        )
                    }
                }
            }
        }
    }
}

private fun openExternally(context: Context, file: File, mimeType: String?, action: OpenFileAction) {
    try {
        context.startActivity(OpenFileIntents.activityIntent(context, OpenFileRequest(file, mimeType, action)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.open_unknown_type, Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun FilePreviewScaffold(
    fileName: String,
    copyText: String?,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val context = LocalContext.current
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
                    if (copyText != null) {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText(fileName, copyText))
                                Toast.makeText(context, R.string.preview_copied, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("preview-copy"),
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = stringResource(R.string.copy),
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { overflowOpen = true },
                            modifier = Modifier.testTag("preview-overflow"),
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.preview_actions),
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
                                    onOpenExternal()
                                },
                                modifier = Modifier.testTag("preview-open-external"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_file)) },
                                onClick = {
                                    overflowOpen = false
                                    onShare()
                                },
                                modifier = Modifier.testTag("preview-share"),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        content(
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@Composable
private fun PreviewLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.testTag("preview-loading"))
    }
}

@Composable
private fun PreviewMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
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
        action?.let {
            Box(modifier = Modifier.padding(top = 20.dp)) { it() }
        }
    }
}

@Composable
private fun TooLargePreview(
    state: FilePreviewLoadState.Ready,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val actual = Formatter.formatShortFileSize(context, state.sizeBytes)
    val limit = Formatter.formatShortFileSize(context, state.maxBytes)
    PreviewMessage(
        title = stringResource(R.string.preview_too_large_title),
        body = stringResource(R.string.preview_too_large_body, actual, limit),
        modifier = modifier.testTag("preview-too-large"),
        action = {
            Button(
                onClick = onOpenExternal,
                modifier = Modifier.testTag("preview-too-large-open-external"),
            ) {
                Text(stringResource(R.string.open_in_another_app))
            }
        },
    )
}

@Composable
internal fun TextPreviewContentView(
    content: TextPreviewContent,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (content.jsonValidation?.valid == false) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("json-invalid-warning"),
            ) {
                Text(
                    text = stringResource(R.string.preview_json_invalid),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
        SelectionContainer {
            Text(
                text = content.displayText,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag("text-preview-content"),
            )
        }
    }
}

@Composable
private fun MarkdownPreviewContent(
    content: TextPreviewContent,
    modifier: Modifier = Modifier,
) {
    var showRaw by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            FilterChip(
                selected = !showRaw,
                onClick = { showRaw = false },
                label = { Text(stringResource(R.string.preview_markdown_rendered)) },
                modifier = Modifier.testTag("markdown-rendered-toggle"),
            )
            FilterChip(
                selected = showRaw,
                onClick = { showRaw = true },
                label = { Text(stringResource(R.string.preview_markdown_raw)) },
                modifier = Modifier.testTag("markdown-raw-toggle"),
            )
        }
        if (showRaw) {
            TextPreviewContentView(
                content = content,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("markdown-raw-content"),
            )
        } else {
            Markdown(
                content = content.displayText,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("markdown-rendered-content"),
                success = { state, components, markdownModifier ->
                    LazyMarkdownSuccess(
                        state = state,
                        components = components,
                        modifier = markdownModifier,
                        contentPadding = PaddingValues(16.dp),
                    )
                },
            )
        }
    }
}

private fun scaled(offset: Offset, factor: Float): Offset = Offset(offset.x * factor, offset.y * factor)

private fun zoomPanDelta(centroid: Offset, width: Int, height: Int, zoom: Float): Offset {
    val center = Offset(width / 2f, height / 2f)
    return (centroid - center) * (1f - zoom)
}

private fun clampedImageOffset(value: Offset, width: Int, height: Int, scale: Float): Offset {
    val maxX = width * (scale - 1f) / 2f
    val maxY = height * (scale - 1f) / 2f
    return Offset(
        x = value.x.coerceIn(-maxX, maxX),
        y = value.y.coerceIn(-maxY, maxY),
    )
}


internal fun imagePreviewRequest(context: Context, file: File): ImageRequest {
    val cacheKey = "file-preview:${file.absolutePath}:${file.length()}:${file.lastModified()}"
    return ImageRequest.Builder(context)
        .data(file)
        .memoryCacheKey(cacheKey)
        .diskCacheKey(cacheKey)
        .build()
}

@Composable
private fun ImagePreviewContent(
    file: File,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val imageModel = remember(file, context) { imagePreviewRequest(context, file) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val nextScale = 2.5f
                            val zoom = nextScale / scale
                            offset = clampedImageOffset(
                                value = scaled(offset, zoom) + zoomPanDelta(tap, size.width, size.height, zoom),
                                width = size.width,
                                height = size.height,
                                scale = nextScale,
                            )
                            scale = nextScale
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    val effectiveZoom = nextScale / scale
                    scale = nextScale
                    offset = if (nextScale <= 1f) {
                        Offset.Zero
                    } else {
                        clampedImageOffset(
                            value = scaled(offset, effectiveZoom) + pan + zoomPanDelta(centroid, size.width, size.height, effectiveZoom),
                            width = size.width,
                            height = size.height,
                            scale = nextScale,
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageModel,
            imageLoader = imageLoader,
            contentDescription = stringResource(R.string.preview_image_content_description, file.name),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
                .testTag("image-preview-image"),
        )
    }
}
