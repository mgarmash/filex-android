package io.github.mgarmash.filex.open

import io.github.mgarmash.filex.work.OpenFileAction

enum class InAppOpenSurface {
    FILE_PREVIEW,
    MEDIA_PLAYER,
}

/** Routes file-family VIEW opens to the matching in-app surface before external fallback. */
object InAppOpenRouting {
    fun surface(fileName: String, mimeType: String?): InAppOpenSurface? = when {
        MediaPlaybackRouting.supportsInAppPlayback(fileName, mimeType) -> InAppOpenSurface.MEDIA_PLAYER
        FilePreviewSupport.kind(fileName, mimeType) != null -> InAppOpenSurface.FILE_PREVIEW
        else -> null
    }

    fun useMediaPlayer(
        fileName: String,
        mimeType: String?,
        action: OpenFileAction = OpenFileAction.VIEW,
        forceExternal: Boolean = false,
    ): Boolean = allowsInAppOpen(action, forceExternal) && surface(fileName, mimeType) == InAppOpenSurface.MEDIA_PLAYER

    fun useInAppPreview(
        fileName: String,
        mimeType: String?,
        action: OpenFileAction,
        forceExternal: Boolean = false,
    ): Boolean = allowsInAppOpen(action, forceExternal) && surface(fileName, mimeType) == InAppOpenSurface.FILE_PREVIEW

    private fun allowsInAppOpen(action: OpenFileAction, forceExternal: Boolean): Boolean =
        action == OpenFileAction.VIEW && !forceExternal
}
