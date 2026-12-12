package io.github.mgarmash.filex.open

import android.content.Context
import android.content.Intent
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class OpenFileIntentsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun fileProviderIntentsUseTheConfiguredRootsAndCorrectGrants() {
        val viewFile = cacheFile("report.pdf")
        val view = OpenFileIntents.viewIntent(context, viewFile, "application/pdf", edit = false)

        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals("application/pdf", view.type)
        assertEquals(context.packageName + ".files", view.data?.authority)
        assertNotNull(view.data)
        assertEquals(view.data, view.clipData?.getItemAt(0)?.uri)
        assertNotEquals(0, view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(0, view.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

        val edit = OpenFileIntents.viewIntent(context, cacheFile("notes.txt"), "text/plain", edit = true)
        assertEquals(Intent.ACTION_EDIT, edit.action)
        assertNotEquals(0, edit.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertNotEquals(0, edit.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

        val pinFile = File(context.filesDir, "pins/Files/docs/notes.txt").apply {
            parentFile?.mkdirs()
            writeText("offline")
        }
        val pin = OpenFileIntents.viewIntent(context, pinFile, "text/plain", edit = false)
        assertEquals(context.packageName + ".files", pin.data?.authority)

        val share = OpenFileIntents.shareIntent(context, cacheFile("archive.zip"), "application/zip")
        @Suppress("DEPRECATION")
        val stream = share.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("application/zip", share.type)
        assertEquals(context.packageName + ".files", stream?.authority)
        assertEquals(stream, share.clipData?.getItemAt(0)?.uri)
        assertNotEquals(0, share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(0, share.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

        val chooser = OpenFileIntents.chooser(share, "Share file")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals(stream, chooser.clipData?.getItemAt(0)?.uri)
        assertNotEquals(0, chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(0, chooser.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test
    fun internalActivityIntentRoundTripsTheOpenRequest() {
        val file = cacheFile("photo.webp")
        val request = OpenFileRequest(file, "image/webp", OpenFileAction.EDIT)

        val intent = OpenFileIntents.activityIntent(context, request)
        val restored = OpenFileIntents.requestFrom(intent)

        assertEquals(OpenFileActivity::class.java.name, intent.component?.className)
        assertEquals(file.absolutePath, restored?.file?.absolutePath)
        assertEquals("image/webp", restored?.mimeType)
        assertEquals(OpenFileAction.EDIT, restored?.action)

        val shareRequest = OpenFileRequest(file, "image/webp", OpenFileAction.SHARE)
        val restoredShare = OpenFileIntents.requestFrom(OpenFileIntents.activityIntent(context, shareRequest))
        assertEquals(OpenFileAction.SHARE, restoredShare?.action)
    }

    @Test
    fun mainActivityPreviewIntentCarriesTheOpenRequest() {
        val file = cacheFile("notes.md")
        val request = OpenFileRequest(file, "text/markdown", OpenFileAction.VIEW, forceExternal = true)

        val intent = OpenFileIntents.mainActivityIntent(context, request)
        val restored = OpenFileIntents.requestFrom(intent)

        assertEquals(OpenFileIntents.ACTION_OPEN_PREVIEW, intent.action)
        assertEquals("io.github.mgarmash.filex.MainActivity", intent.component?.className)
        assertEquals(file.absolutePath, restored?.file?.absolutePath)
        assertEquals("text/markdown", restored?.mimeType)
        assertEquals(OpenFileAction.VIEW, restored?.action)
        assertEquals(true, restored?.forceExternal)
    }

    private fun cacheFile(name: String): File =
        File(context.cacheDir, "open/test/$name").apply {
            parentFile?.mkdirs()
            writeText("test")
        }
}
