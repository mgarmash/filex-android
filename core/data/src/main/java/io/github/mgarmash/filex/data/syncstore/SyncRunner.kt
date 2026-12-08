package io.github.mgarmash.filex.data.syncstore

import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.upload.UploadBookmarkStore
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.sync.AuthFailure
import io.github.mgarmash.filex.sync.PinSpec
import io.github.mgarmash.filex.sync.RemoteRootMissing
import io.github.mgarmash.filex.sync.RunMode
import io.github.mgarmash.filex.sync.RunResult
import io.github.mgarmash.filex.sync.RunStatus
import io.github.mgarmash.filex.sync.SyncListener
import io.github.mgarmash.filex.sync.engine.SyncEngine
import io.github.mgarmash.filex.sync.local.JvmLocalFs
import java.io.File
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Runs one persisted pin and reflects the pass into its Room status fields.
 * A file pin's engine root is the parent directory, because file-pin snapshots
 * are keyed by the file's basename; folder pins use the pinned folder itself.
 */
class SyncRunner(
    private val filesDir: File,
    private val database: FilexDatabase,
    private val api: FilexApi,
    private val uploader: Uploader,
    private val bookmarks: UploadBookmarkStore,
    private val settings: SettingsStore,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val listener: SyncListener = SyncListener.None,
) {
    private val pinDao = database.pinDao()

    suspend fun run(pinId: Long, mode: RunMode = RunMode.SCHEDULED): RunResult {
        val pin = pinDao.get(pinId) ?: throw IllegalArgumentException("pin $pinId does not exist")
        pinDao.updateStatus(pinId, PinStatus.SYNCING, null)
        return try {
            val remotePath = RemotePath.parse(pin.remotePath)
            val isFile = pin.kind == PinKind.FILE
            val engine = SyncEngine(
                remote = ApiRemoteFs(api, uploader, bookmarks),
                local = JvmLocalFs(localRoot(filesDir, remotePath, isFile)),
                store = RoomSyncStateStore(database),
                clock = clock,
                zone = zone,
                transfers = settings.transfers.first().coerceIn(1, MAX_TRANSFERS),
                listeners = listener,
            )
            val result = engine.run(
                PinSpec(id = pinId, remoteRoot = pin.remotePath, isFile = isFile),
                mode,
            )
            pinDao.updateStatus(pinId, pinStatusFor(result.status), statusDetail(result))
            pinDao.updateRunResult(
                pinId = pinId,
                lastSuccessAt = if (countsAsSuccessfulPass(result.status)) clock.millis() else pin.lastSuccessAt,
                lastRunJson = runResultJson(result),
            )
            result
        } catch (error: CancellationException) {
            pinDao.updateStatus(pinId, PinStatus.ERROR, "sync cancelled")
            throw error
        } catch (error: Exception) {
            pinDao.updateStatus(pinId, pinStatusFor(error), error.message ?: error.javaClass.simpleName)
            throw error
        }
    }

    private fun pinStatusFor(status: RunStatus): PinStatus = when (status) {
        RunStatus.SUCCESS, RunStatus.IN_STEP -> PinStatus.IDLE
        RunStatus.HOLDING -> PinStatus.HOLDING
        RunStatus.ERROR -> PinStatus.ERROR
        RunStatus.REMOTE_MISSING -> PinStatus.REMOTE_MISSING
        RunStatus.LOCAL_MISSING -> PinStatus.LOCAL_MISSING
        RunStatus.AUTH_REQUIRED -> PinStatus.AUTH_REQUIRED
    }

    private fun pinStatusFor(error: Throwable): PinStatus = when {
        hasCause<AuthFailure>(error) -> PinStatus.AUTH_REQUIRED
        hasCause<RemoteRootMissing>(error) -> PinStatus.REMOTE_MISSING
        else -> PinStatus.ERROR
    }

    private fun countsAsSuccessfulPass(status: RunStatus): Boolean =
        status == RunStatus.SUCCESS || status == RunStatus.IN_STEP || status == RunStatus.HOLDING

    private fun statusDetail(result: RunResult): String? {
        if (result.status == RunStatus.SUCCESS || result.status == RunStatus.IN_STEP || result.status == RunStatus.HOLDING) {
            return null
        }
        val issue = result.issues.firstOrNull { it.rel.isEmpty() } ?: result.issues.firstOrNull() ?: return null
        return if (issue.rel.isEmpty()) issue.detail else "${issue.rel}: ${issue.detail}"
    }

    private fun runResultJson(result: RunResult): String = buildJsonObject {
        put("planned", result.planned)
        put("applied", result.applied)
        put("uploaded", result.uploaded)
        put("downloaded", result.downloaded)
        put("removedHere", result.removedHere)
        put("removedServer", result.removedServer)
        put("conflicts", result.conflicts)
        put("identical", result.identical)
        put("held", result.held)
        put("failed", result.failed)
        put("durationMs", result.durationMs)
        put("status", result.status.name)
    }.toString()

    private inline fun <reified T : Throwable> hasCause(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    companion object {
        private const val MAX_TRANSFERS = 4

        /** The local mirror root used by [JvmLocalFs], confined to `filesDir/pins`. */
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

        private fun isSafeStorageName(storage: String): Boolean =
            storage.isNotEmpty() && storage != "." && storage != ".." && '/' !in storage && '\\' !in storage
    }
}
