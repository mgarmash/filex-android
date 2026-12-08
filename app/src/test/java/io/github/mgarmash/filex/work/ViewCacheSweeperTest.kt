package io.github.mgarmash.filex.work

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewCacheSweeperTest {
    @Test
    fun sweepEvictsLeastRecentlyUsedAndPrunesEmptyCacheDirectory() = runTest {
        val root = createTempDirectory(prefix = "filex-cache").toFile()
        try {
            var now = 1_000L
            val sweeper = ViewCacheSweeper(root) { now }
            val oldFile = File(root, "open/old/report.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4))
            }
            val newFile = File(root, "open/new/report.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4))
            }
            sweeper.touch(oldFile)
            now = 2_000L
            sweeper.touch(newFile)

            val freed = sweeper.sweep(limitBytes = 4)

            assertEquals(4L, freed)
            assertFalse(oldFile.exists())
            assertFalse(File(root, "open/old").exists())
            assertTrue(newFile.isFile)
        } finally {
            root.deleteRecursively()
        }
    }


    @Test
    fun sweepCoversLegacyAndAccountScopedViewCacheLayouts() = runTest {
        val root = createTempDirectory(prefix = "filex-cache").toFile()
        try {
            var now = 1_000L
            val sweeper = ViewCacheSweeper(root) { now }
            val legacyFile = File(root, "open/legacy-digest/report.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4))
            }
            val accountFile = File(root, "open/00000000-0000-4000-8000-000000000001/digest/report.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(4))
            }
            sweeper.touch(legacyFile)
            now = 2_000L
            sweeper.touch(accountFile)

            val freed = sweeper.sweep(limitBytes = 4)

            assertEquals(4L, freed)
            assertFalse(legacyFile.exists())
            assertTrue(accountFile.isFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun touchDoesNotOverwriteTheServerModificationTime() {
        val root = createTempDirectory(prefix = "filex-cache").toFile()
        try {
            val file = File(root, "open/item/report.bin").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(1))
                setLastModified(123_456L)
            }

            ViewCacheSweeper(root) { 999_000L }.touch(file)

            assertEquals(123_456L, file.lastModified())
        } finally {
            root.deleteRecursively()
        }
    }
}
