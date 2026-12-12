package io.github.mgarmash.filex.ui.preview

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.open.FilePreviewSupport
import io.github.mgarmash.filex.open.OpenFilePaths
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PdfViewerError {
    FILE_MISSING,
    FILE_TOO_LARGE,
    TOO_MANY_PAGES,
    INVALID_DOCUMENT,
}

data class PdfViewerUiState(
    val fileName: String,
    val loading: Boolean = true,
    val file: File? = null,
    val fileBytes: Long = 0L,
    val pages: List<PdfPageSpec> = emptyList(),
    val error: PdfViewerError? = null,
)

sealed interface PdfPageRenderResult {
    data class Success(val bitmap: Bitmap) : PdfPageRenderResult
    data object Failure : PdfPageRenderResult
}

class PdfViewerViewModel(
    private val file: File,
    private val cacheDir: File,
    private val filesDir: File,
    private val documentFactory: PdfDocumentFactory = PlatformPdfDocumentFactory(),
    private val workDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val pipelineLock = Any()
    @Volatile
    private var pipeline: PdfRenderPipeline? = null
    private var cleared = false

    private val mutableUiState = MutableStateFlow(PdfViewerUiState(fileName = file.name))
    val uiState: StateFlow<PdfViewerUiState> = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = withContext(workDispatcher) { loadDocument() }
            mutableUiState.value = loaded
        }
    }

    suspend fun renderPage(page: PdfPageSpec, targetWidthPx: Int): PdfPageRenderResult {
        val current = pipeline ?: return PdfPageRenderResult.Failure
        return withContext(workDispatcher) {
            try {
                PdfPageRenderResult.Success(current.renderPage(page.index, targetWidthPx))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                PdfPageRenderResult.Failure
            }
        }
    }

    private fun loadDocument(): PdfViewerUiState {
        if (!OpenFilePaths.isSupportedOpenPath(cacheDir, filesDir, file) || !file.isFile) {
            return PdfViewerUiState(
                fileName = file.name,
                loading = false,
                error = PdfViewerError.FILE_MISSING,
            )
        }
        val bytes = file.length()
        if (bytes > FilePreviewSupport.PDF_MAX_BYTES) {
            return PdfViewerUiState(
                fileName = file.name,
                loading = false,
                file = file,
                fileBytes = bytes,
                error = PdfViewerError.FILE_TOO_LARGE,
            )
        }

        var document: PdfDocument? = null
        return try {
            document = documentFactory.open(file)
            val error = when {
                document.pageCount <= 0 -> PdfViewerError.INVALID_DOCUMENT
                document.pageCount > FilePreviewSupport.PDF_MAX_PAGES -> PdfViewerError.TOO_MANY_PAGES
                else -> null
            }
            if (error != null) {
                document.close()
                document = null
                return PdfViewerUiState(
                    fileName = file.name,
                    loading = false,
                    file = file,
                    fileBytes = bytes,
                    error = error,
                )
            }
            val openedPipeline = PdfRenderPipeline(document)
            synchronized(pipelineLock) {
                if (cleared) {
                    openedPipeline.close()
                } else {
                    pipeline = openedPipeline
                }
            }
            document = null
            PdfViewerUiState(
                fileName = file.name,
                loading = false,
                file = file,
                fileBytes = bytes,
                pages = openedPipeline.pages,
            )
        } catch (_: Exception) {
            PdfViewerUiState(
                fileName = file.name,
                loading = false,
                file = file,
                fileBytes = bytes,
                error = PdfViewerError.INVALID_DOCUMENT,
            )
        } finally {
            document?.close()
        }
    }

    override fun onCleared() {
        val toClose = synchronized(pipelineLock) {
            cleared = true
            pipeline.also { pipeline = null }
        }
        runCatching { toClose?.close() }
    }

    class Factory(
        private val file: File,
        context: Context,
    ) : ViewModelProvider.Factory {
        private val cacheDir = context.applicationContext.cacheDir
        private val filesDir = context.applicationContext.filesDir

        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(PdfViewerViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return PdfViewerViewModel(file, cacheDir, filesDir) as T
        }
    }
}
