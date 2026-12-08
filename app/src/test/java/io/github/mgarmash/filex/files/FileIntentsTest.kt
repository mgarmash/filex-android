package io.github.mgarmash.filex.files

import android.content.Context
import android.content.Intent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FileIntentsTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun outgoingIntentsUseContentUrisResolvedMimeAndPerIntentGrants() {
        val pdf = cacheFile("report.pdf")
        val share = FileIntents.share(context, pdf, "application/octet-stream")

        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("application/pdf", share.type)
        assertTrue(share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(share.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION == 0)
        val sharedUri = share.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull(sharedUri)
        assertEquals("content", sharedUri?.scheme)
        assertTrue(sharedUri.toString().contains(context.packageName))
        assertNotNull(share.clipData)
        assertEquals(sharedUri, share.clipData?.getItemAt(0)?.uri)

        val text = cacheFile("notes.txt")
        val edit = FileIntents.view(context, text, null, edit = true)

        assertEquals(Intent.ACTION_EDIT, edit.action)
        assertEquals("text/plain", edit.type)
        assertEquals("content", edit.data?.scheme)
        assertTrue(edit.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(edit.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
    }

    private fun cacheFile(name: String): File {
        val file = File(File(context.cacheDir, "open"), "test-$name")
        file.parentFile?.mkdirs()
        file.writeText("test")
        return file
    }
}
