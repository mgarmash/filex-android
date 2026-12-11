package io.github.mgarmash.filex.update

import java.io.File

/** Owns the private update-artifact directory and its bounded cleanup rules. */
class UpdateApkStorage(
    filesDir: File,
    cacheDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val updatesDir: File = File(filesDir, "updates")
    private val legacyUpdatesDir: File = File(cacheDir, "updates")
    private val canonicalManagedDirs: List<File> by lazy {
        listOf(canonical(updatesDir), canonical(legacyUpdatesDir))
    }

    fun deleteSuperseded(keep: File) {
        val kept = canonical(keep)
        canonicalManagedDirs.forEach { dir ->
            dir.listFiles().orEmpty().forEach { file ->
                if (!file.isFile || !isUpdateArtifactName(file.name)) return@forEach
                if (canonical(file) != kept) file.delete()
            }
        }
    }

    fun deleteStalePartials(): Int {
        val cutoff = clock() - STALE_PARTIAL_AFTER_MS
        var deleted = 0
        canonicalManagedDirs.forEach { dir ->
            dir.listFiles().orEmpty().forEach { file ->
                if (!file.isFile || !file.name.endsWith(PART_SUFFIX) || file.lastModified() >= cutoff) return@forEach
                if (file.delete()) deleted++
            }
        }
        return deleted
    }

    fun deleteManagedFile(path: String): Boolean = deleteManagedFile(File(path))

    fun deleteManagedFile(file: File): Boolean {
        if (!isManagedUpdateFile(file)) return false
        return file.delete()
    }

    fun isManagedUpdateFile(file: File): Boolean {
        if (!isUpdateArtifactName(file.name)) return false
        val parent = canonical(file).parentFile ?: return false
        return parent in canonicalManagedDirs
    }

    private fun canonical(file: File): File = runCatching { file.canonicalFile }.getOrElse { file.absoluteFile }

    private fun isUpdateArtifactName(name: String): Boolean =
        name.endsWith(APK_SUFFIX) || name.endsWith(PART_SUFFIX)

    companion object {
        const val STALE_PARTIAL_AFTER_MS = 24L * 60L * 60L * 1000L
        private const val APK_SUFFIX = ".apk"
        private const val PART_SUFFIX = ".apk.part"
    }
}
