package io.github.mgarmash.filex.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateIntentsTest {

    @Test
    fun installMimeTypeIsCanonicalPlatformApkType() {
        // The platform package installer registers for exactly this hyphenated type
        // ("application/vnd.android.package-archive"). A mismatch makes the install
        // intent unresolvable on real devices; pin the constant as a regression guard.
        assertEquals("application/vnd.android.package-archive", UpdateIntents.APK_MIME_TYPE)
    }
}
