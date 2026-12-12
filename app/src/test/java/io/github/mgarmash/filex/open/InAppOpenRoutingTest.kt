package io.github.mgarmash.filex.open

import io.github.mgarmash.filex.work.OpenFileAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppOpenRoutingTest {
    @Test
    fun mediaPreviewableAndExternalFamiliesChooseTheExpectedSurface() {
        assertEquals(InAppOpenSurface.MEDIA_PLAYER, InAppOpenRouting.surface("clip.mp4", null))
        assertEquals(InAppOpenSurface.MEDIA_PLAYER, InAppOpenRouting.surface("song.flac", null))
        assertEquals(InAppOpenSurface.FILE_PREVIEW, InAppOpenRouting.surface("notes.txt", null))
        assertEquals(InAppOpenSurface.FILE_PREVIEW, InAppOpenRouting.surface("photo.png", null))
        assertEquals(InAppOpenSurface.FILE_PREVIEW, InAppOpenRouting.surface("readme.md", null))
        assertEquals(InAppOpenSurface.FILE_PREVIEW, InAppOpenRouting.surface("report.pdf", null))
        assertNull(InAppOpenRouting.surface("archive.zip", null))
    }

    @Test
    fun onlyPlainViewOpensUseInAppSurfaces() {
        assertTrue(InAppOpenRouting.useMediaPlayer("clip.mp4", null))
        assertTrue(InAppOpenRouting.useInAppPreview("notes.txt", null, OpenFileAction.VIEW))
        assertTrue(InAppOpenRouting.useInAppPreview("report.pdf", null, OpenFileAction.VIEW))

        assertFalse(
            InAppOpenRouting.useMediaPlayer(
                fileName = "clip.mp4",
                mimeType = null,
                forceExternal = true,
            ),
        )
        assertFalse(
            InAppOpenRouting.useInAppPreview(
                fileName = "notes.txt",
                mimeType = null,
                action = OpenFileAction.VIEW,
                forceExternal = true,
            ),
        )
        assertFalse(
            InAppOpenRouting.useInAppPreview(
                fileName = "report.pdf",
                mimeType = null,
                action = OpenFileAction.VIEW,
                forceExternal = true,
            ),
        )
        assertFalse(InAppOpenRouting.useInAppPreview("notes.txt", null, OpenFileAction.SHARE))
        assertFalse(
            InAppOpenRouting.useMediaPlayer(
                fileName = "clip.mp4",
                mimeType = null,
                action = OpenFileAction.EDIT,
            ),
        )
    }
}
