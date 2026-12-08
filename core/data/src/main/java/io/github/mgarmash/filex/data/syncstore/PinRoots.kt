package io.github.mgarmash.filex.data.syncstore

import io.github.mgarmash.filex.model.RemotePath
import java.io.File

internal object PinRoots {
    /** The local mirror root used by the sync engine, confined to `filesDir/pins`. */
    fun localRoot(filesDir: File, remotePath: RemotePath, isFile: Boolean): File {
        val mirrorPath = if (isFile) remotePath.parent() else remotePath
        require(isSafeStorageName(mirrorPath.storage)) { "storage name cannot be represented safely on disk" }
        val pinsRoot = File(filesDir, "pins")
        var out = File(pinsRoot, mirrorPath.storage)
        if (mirrorPath.rel.isNotEmpty()) {
            for (segment in mirrorPath.rel.split('/')) {
                out = File(out, segment)
            }
        }
        val canonicalPins = pinsRoot.canonicalFile
        val canonicalOut = out.canonicalFile
        require(
            canonicalOut.path == canonicalPins.path ||
                canonicalOut.path.startsWith(canonicalPins.path + File.separator),
        ) { "pin mirror escapes filesDir/pins" }
        return out
    }

    fun pinnedFile(filesDir: File, remotePath: RemotePath, isFile: Boolean): File {
        val root = localRoot(filesDir, remotePath, isFile)
        return if (isFile) File(root, remotePath.name) else root
    }

    private fun isSafeStorageName(storage: String): Boolean =
        storage.isNotEmpty() && storage != "." && storage != ".." && '/' !in storage && '\\' !in storage
}
