package io.github.mgarmash.filex.open

import io.github.mgarmash.filex.model.RemotePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPlaybackRoutingTest {
    @Test
    fun audioAndVideoAreSupportedButDocumentsAreNot() {
        assertTrue(MediaPlaybackRouting.supportsInAppPlayback("clip.mp4", null))
        assertTrue(MediaPlaybackRouting.supportsInAppPlayback("song.flac", null))
        assertFalse(MediaPlaybackRouting.supportsInAppPlayback("report.pdf", null))
    }

    @Test
    fun localPinnedFileWinsEvenWhenOffline() {
        val choice = MediaPlaybackRouting.choosePlayback(
            path = mediaPath(),
            mimeType = "video/mp4",
            localFilePath = "/data/offline/clip #1.mp4",
            serverUrl = null,
            networkAvailable = false,
        )

        assertEquals(
            MediaPlaybackChoice.Ready(
                source = MediaPlaybackSource.LOCAL_FILE,
                uri = "file:/data/offline/clip%20%231.mp4",
                mimeType = "video/mp4",
                family = FileTypeFamily.VIDEO,
            ),
            choice,
        )
    }

    @Test
    fun onlineRemoteMediaUsesTheAuthenticatedRangeStreamUrl() {
        val choice = MediaPlaybackRouting.choosePlayback(
            path = mediaPath(),
            mimeType = null,
            localFilePath = null,
            serverUrl = "https://files.example/",
            networkAvailable = true,
        ) as MediaPlaybackChoice.Ready

        assertEquals(MediaPlaybackSource.RANGE_STREAM, choice.source)
        assertEquals(
            "https://files.example/api/files/manager?action=download&path=Files%3A%2F%2Fvideos%2Fclip.mp4",
            choice.uri,
        )
        assertEquals("video/mp4", choice.mimeType)
        assertEquals(FileTypeFamily.VIDEO, choice.family)
    }

    @Test
    fun offlineRemoteMediaIsUnavailableInsteadOfFallingBackToExternalOpen() {
        val choice = MediaPlaybackRouting.choosePlayback(
            path = mediaPath(),
            mimeType = "video/mp4",
            localFilePath = null,
            serverUrl = "https://files.example",
            networkAvailable = false,
        )

        assertEquals(MediaPlaybackChoice.Unavailable, choice)
    }

    @Test
    fun unsupportedTypesDoNotChooseAPlaybackSource() {
        val choice = MediaPlaybackRouting.choosePlayback(
            path = RemotePath.parse("Files://docs/report.pdf"),
            mimeType = "application/pdf",
            localFilePath = "/data/offline/report.pdf",
            serverUrl = "https://files.example",
            networkAvailable = true,
        )

        assertEquals(MediaPlaybackChoice.Unsupported, choice)
    }

    @Test
    fun streamUrlKeepsServerPathPrefixAndEncodesRemotePath() {
        val url = MediaPlaybackRouting.downloadUrl(
            serverUrl = "files.example/filex/",
            path = RemotePath.parse("Files://media/clip #1.mp4"),
        )

        assertEquals(
            "https://files.example/filex/api/files/manager?action=download&path=Files%3A%2F%2Fmedia%2Fclip%20%231.mp4",
            url,
        )
    }

    @Test
    fun invalidServerUrlIsUnavailable() {
        val choice = MediaPlaybackRouting.choosePlayback(
            path = mediaPath(),
            mimeType = "video/mp4",
            localFilePath = null,
            serverUrl = "not a url",
            networkAvailable = true,
        )

        assertEquals(MediaPlaybackChoice.Unavailable, choice)
    }

    private fun mediaPath(): RemotePath = RemotePath.parse("Files://videos/clip.mp4")
}
