package io.github.mgarmash.filex.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateApkStorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun updatesDirectoryIsPrivateFilesStorageNotCache() {
        val filesDir = temporaryFolder.newFolder("files")
        val cacheDir = temporaryFolder.newFolder("cache")

        val storage = UpdateApkStorage(filesDir, cacheDir)

        assertEquals(File(filesDir, "updates"), storage.updatesDir)
        assertFalse(storage.updatesDir.absolutePath.startsWith(cacheDir.absolutePath + File.separator))
    }

    @Test
    fun deleteSupersededKeepsOnlyTheNewestVerifiedArtifact() {
        val filesDir = temporaryFolder.newFolder("files")
        val cacheDir = temporaryFolder.newFolder("cache")
        val storage = UpdateApkStorage(filesDir, cacheDir)
        val keep = artifact(storage.updatesDir, "filex-0.4.1.apk")
        val oldApk = artifact(storage.updatesDir, "filex-0.4.0.apk")
        val orphanPart = artifact(storage.updatesDir, "filex-0.4.0.apk.part")
        val legacyApk = artifact(File(cacheDir, "updates"), "filex-0.3.0.apk")
        val unrelated = artifact(storage.updatesDir, "notes.txt")

        storage.deleteSuperseded(keep)

        assertTrue(keep.isFile)
        assertFalse(oldApk.exists())
        assertFalse(orphanPart.exists())
        assertFalse(legacyApk.exists())
        assertTrue(unrelated.isFile)
    }

    @Test
    fun deleteStalePartialsRemovesOnlyExpiredPartialDownloads() {
        val filesDir = temporaryFolder.newFolder("files")
        val cacheDir = temporaryFolder.newFolder("cache")
        var now = 10L * UpdateApkStorage.STALE_PARTIAL_AFTER_MS
        val storage = UpdateApkStorage(filesDir, cacheDir) { now }
        val stale = artifact(storage.updatesDir, "filex-0.4.0.apk.part")
        val fresh = artifact(storage.updatesDir, "filex-0.4.1.apk.part")
        val apk = artifact(storage.updatesDir, "filex-0.4.1.apk")
        assertTrue(stale.setLastModified(now - UpdateApkStorage.STALE_PARTIAL_AFTER_MS - 1))
        assertTrue(fresh.setLastModified(now))

        val deleted = storage.deleteStalePartials()

        assertEquals(1, deleted)
        assertFalse(stale.exists())
        assertTrue(fresh.isFile)
        assertTrue(apk.isFile)
    }

    @Test
    fun deleteManagedFileRefusesPathsOutsideUpdateArtifactDirectories() {
        val filesDir = temporaryFolder.newFolder("files")
        val cacheDir = temporaryFolder.newFolder("cache")
        val storage = UpdateApkStorage(filesDir, cacheDir)
        val managed = artifact(storage.updatesDir, "filex-0.4.1.apk")
        val outside = artifact(filesDir, "filex-0.4.1.apk")

        assertTrue(storage.deleteManagedFile(managed))
        assertFalse(storage.deleteManagedFile(outside))
        assertFalse(managed.exists())
        assertTrue(outside.isFile)
    }

    private fun artifact(dir: File, name: String): File = File(dir, name).apply {
        parentFile?.mkdirs()
        writeBytes(byteArrayOf(1, 2, 3))
    }
}
