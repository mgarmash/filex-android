package io.github.mgarmash.filex.ui.preview

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.open.FilePreviewSupport
import java.io.File

/** PDF surface embedded in the unified file-preview scaffold. */
@Composable
fun PdfFilePreview(
    file: File,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pdfViewModel: PdfViewerViewModel = viewModel(
        key = "pdf-${file.absolutePath}",
        factory = PdfViewerViewModel.Factory(file, context),
    )
    val state by pdfViewModel.uiState.collectAsStateWithLifecycle()

    PdfViewerContent(
        state = state,
        onOpenExternal = onOpenExternal,
        renderPage = pdfViewModel::renderPage,
        modifier = modifier,
    )
}

@Composable
internal fun PdfViewerContent(
    state: PdfViewerUiState,
    onOpenExternal: () -> Unit,
    renderPage: suspend (PdfPageSpec, Int) -> PdfPageRenderResult,
    modifier: Modifier = Modifier,
) {
    when {
        state.loading -> PdfLoadingContent(modifier = modifier.fillMaxSize())
        state.error != null -> PdfErrorContent(
            state = state,
            onOpenExternal = onOpenExternal,
            modifier = modifier.fillMaxSize(),
        )
        else -> PdfPagesContent(
            state = state,
            renderPage = renderPage,
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun PdfLoadingContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Text(
            text = stringResource(R.string.pdf_preview_loading),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun PdfErrorContent(
    state: PdfViewerUiState,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val body = when (state.error) {
        PdfViewerError.FILE_MISSING -> stringResource(R.string.open_file_missing)
        PdfViewerError.FILE_TOO_LARGE -> stringResource(
            R.string.pdf_preview_too_large_body,
            Formatter.formatShortFileSize(context, FilePreviewSupport.PDF_MAX_BYTES),
        )
        PdfViewerError.TOO_MANY_PAGES -> stringResource(
            R.string.pdf_preview_too_many_pages_body,
            FilePreviewSupport.PDF_MAX_PAGES,
        )
        PdfViewerError.INVALID_DOCUMENT, null -> stringResource(R.string.pdf_preview_invalid_body)
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = stringResource(R.string.pdf_preview_unavailable_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (state.file != null) {
            Button(
                onClick = onOpenExternal,
                modifier = Modifier
                    .padding(top = 20.dp)
                    .testTag("pdf-error-open-external"),
            ) {
                Text(stringResource(R.string.open_in_another_app))
            }
        }
    }
}

@Composable
private fun PdfPagesContent(
    state: PdfViewerUiState,
    renderPage: suspend (PdfPageSpec, Int) -> PdfPageRenderResult,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val currentPage by remember(state.pages.size) {
        derivedStateOf {
            (listState.firstVisibleItemIndex + 1).coerceIn(1, state.pages.size.coerceAtLeast(1))
        }
    }
    Box(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val targetWidthPx = with(density) {
                (maxWidth - 32.dp).coerceAtLeast(1.dp).roundToPx()
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("pdf-pages"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.pages, key = { it.index }) { page ->
                    PdfPageItem(
                        page = page,
                        pageCount = state.pages.size,
                        targetWidthPx = targetWidthPx,
                        renderPage = renderPage,
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            tonalElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .testTag("pdf-page-indicator"),
        ) {
            Text(
                text = stringResource(R.string.pdf_page_indicator_format, currentPage, state.pages.size),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun PdfPageItem(
    page: PdfPageSpec,
    pageCount: Int,
    targetWidthPx: Int,
    renderPage: suspend (PdfPageSpec, Int) -> PdfPageRenderResult,
) {
    val density = LocalDensity.current
    val heightPx = remember(page, targetWidthPx) {
        PdfRenderPipeline.fitWidthHeightPx(page.width, page.height, targetWidthPx)
    }
    val rendered by produceState<PdfPageRenderResult?>(
        initialValue = null,
        page.index,
        targetWidthPx,
    ) {
        value = renderPage(page, targetWidthPx)
    }
    val pageDescription = stringResource(
        R.string.pdf_page_content_description_format,
        page.index + 1,
        pageCount,
    )
    Surface(
        shape = RoundedCornerShape(4.dp),
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { heightPx.toDp() })
            .testTag("pdf-page-${page.index}"),
    ) {
        when (val result = rendered) {
            null -> Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator()
            }
            PdfPageRenderResult.Failure -> Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(
                    text = stringResource(R.string.pdf_page_render_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp),
                )
            }
            is PdfPageRenderResult.Success -> Image(
                bitmap = result.bitmap.asImageBitmap(),
                contentDescription = pageDescription,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
