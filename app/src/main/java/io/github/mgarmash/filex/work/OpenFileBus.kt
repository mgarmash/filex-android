package io.github.mgarmash.filex.work

import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class OpenFileAction { VIEW, EDIT, SHARE }

data class OpenFileRequest(
    val file: File,
    val mimeType: String?,
    val action: OpenFileAction = OpenFileAction.VIEW,
    val forceExternal: Boolean = false,
)

/** In-process signal used when an OPEN transfer finishes while the app is in the foreground. */
class OpenFileBus {
    private val mutableRequests = MutableSharedFlow<OpenFileRequest>(extraBufferCapacity = 4)
    val requests: SharedFlow<OpenFileRequest> = mutableRequests.asSharedFlow()

    fun emit(request: OpenFileRequest) {
        mutableRequests.tryEmit(request)
    }
}
