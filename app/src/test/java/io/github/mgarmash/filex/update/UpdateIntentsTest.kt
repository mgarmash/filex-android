package io.github.mgarmash.filex.update

import android.content.Intent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class UpdateIntentsTest {

    @Test
    fun installIntentUsesCanonicalPlatformApkMimeTypeAndProviderUri() {
        val context = RuntimeEnvironment.getApplication()
        val apk = File(context.filesDir, "updates/filex-9.9.9.apk").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }

        val intent = UpdateIntents.installIntent(context, apk)

        // The platform package installer registers for exactly this hyphenated type;
        // a mismatch makes the intent unresolvable on real devices.
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("content", intent.data?.scheme)
        assertTrue(intent.data.toString().startsWith("content://${context.packageName}.files/"))
    }
}
