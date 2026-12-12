package io.github.mgarmash.filex.open

import java.io.File

/** Validates that an internal open/preview target lives in one of the app's managed file roots. */
object OpenFilePaths {
    fun isSupportedOpenPath(cacheDir: File, filesDir: File, file: File): Boolean {
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val roots = listOf(File(cacheDir, "open"), File(filesDir, "pins"))
        return roots.any { root ->
            val rootPath = runCatching { root.canonicalFile.path }.getOrNull() ?: return@any false
            canonical.path.startsWith(rootPath + File.separator)
        }
    }
}
