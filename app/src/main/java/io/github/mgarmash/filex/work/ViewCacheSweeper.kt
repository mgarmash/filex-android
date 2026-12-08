package io.github.mgarmash.filex.work

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** LRU eviction for cacheDir/open. Pinned content is outside the cache tree and is never visited. */
class ViewCacheSweeper(
    private val cacheDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val ACCESS_FILE = ".filex-access"
    }

    suspend fun sweep(limitBytes: Long): Long = withContext(Dispatchers.IO) {
        val root = File(cacheDir, "open")
        if (!root.isDirectory) return@withContext 0L
        val files = root.walkTopDown()
            .filter { it.isFile && it.name != ACCESS_FILE && !it.name.startsWith(".filex-part-") }
            .sortedBy { accessTime(it) }
            .toList()
        var total = files.sumOf { it.length() }
        var freed = 0L
        for (file in files) {
            if (total <= limitBytes) break
            val length = file.length()
            if (file.delete()) {
                File(file.parentFile, ACCESS_FILE).delete()
                total -= length
                freed += length
            }
        }
        pruneEmptyDirectories(root)
        freed
    }

    fun touch(file: File) {
        file.parentFile?.mkdirs()
        File(file.parentFile, ACCESS_FILE).writeText(clock().toString())
    }

    private fun accessTime(file: File): Long {
        val marker = File(file.parentFile, ACCESS_FILE)
        return runCatching { marker.readText().trim().toLong() }.getOrNull() ?: file.lastModified()
    }

    private fun pruneEmptyDirectories(root: File) {
        root.walkBottomUp().forEach { file ->
            if (file.isDirectory && file != root && file.listFiles()?.isEmpty() == true) file.delete()
        }
    }
}
