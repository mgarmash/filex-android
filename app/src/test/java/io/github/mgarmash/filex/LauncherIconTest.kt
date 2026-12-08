package io.github.mgarmash.filex

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LauncherIconTest {
    @Test
    fun applicationUsesTheFilexAdaptiveLauncherIcon() {
        val context = RuntimeEnvironment.getApplication()

        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
    }
}
