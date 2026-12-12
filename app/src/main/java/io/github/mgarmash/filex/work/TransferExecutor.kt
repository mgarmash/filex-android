package io.github.mgarmash.filex.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.FilexApiException
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import io.github.mgarmash.filex.api.PreconditionFailedException
import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.api.upload.UploadBookmarkStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.notify.Notifier
import io.github.mgarmash.filex.notify.TransferNotifier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.Channels
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Executes one durable transfer row and maps every outcome to both Room and a WorkManager result. */
class TransferExecutor(
    private val context: Context,
    private val database: FilexDatabase,
    private val connectionFactory: ServerConnectionProvider,
    private val bookmarks: (AccountId) -> UploadBookmarkStore,
    private val notifier: TransferNotifier,
    private val localNotifier: Notifier,
    private val openFileBus: OpenFileBus,
    private val onUnauthorized: (AccountId) -> Unit,
    private val enqueueCacheSweep: () -> Unit,
    private val isForeground: () -> Boolean = { false },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.transferDao()
    private val uploadSourceFactory = LocalUploadSourceFactory(context)

    suspend fun execute(
        accountId: AccountId,
        transferId: Long,
        setWorkerForeground: suspend (ForegroundInfo) -> Unit,
    ): ListenableWorker.Result {
        val row = dao.getAnyAccount(transferId) ?: return ListenableWorker.Result.success()
        if (row.accountId != accountId) return ListenableWorker.Result.success()
        when (row.state) {
            TransferState.DONE -> return ListenableWorker.Result.success()
            TransferState.FAILED -> return ListenableWorker.Result.failure()
            TransferState.CANCELLED -> return ListenableWorker.Result.success()
            TransferState.QUEUED,
            TransferState.RUNNING,
            -> Unit
        }

        val connection = try {
            connectionFactory.connection(row.accountId)
        } catch (error: IllegalArgumentException) {
            null
        }
        if (connection == null) {
            fail(row, "Server is not configured")
            return ListenableWorker.Result.failure()
        }

        val now = clock()
        if (dao.updateState(row.accountId, row.id, TransferState.RUNNING, row.bytesDone, null, now) == 0) {
            return ListenableWorker.Result.success()
        }
        val running = row.copy(state = TransferState.RUNNING, bytesDone = row.bytesDone, error = null, updatedAt = now)
        notifier.createChannels()
        notifier.showProgress(running, row.bytesDone)
        if (row.size > FOREGROUND_THRESHOLD_BYTES) {
            setWorkerForeground(foregroundInfo(running))
        }

        return try {
            var downloadedFile: File? = null
            val completedBytes = when (row.direction) {
                TransferDirection.DOWN -> {
                    val outcome = download(running, connection.api)
                    downloadedFile = outcome.file
                    outcome.size
                }
                TransferDirection.UP -> upload(running, connection.uploader)
            }
            val finishedAt = clock()
            val finalRow = running.copy(
                state = TransferState.DONE,
                bytesDone = completedBytes,
                error = null,
                updatedAt = finishedAt,
            )
            val markedDone = dao.updateState(row.accountId, row.id, TransferState.DONE, finalRow.bytesDone, null, finishedAt)
            notifier.cancelProgress(row.id)
            if (markedDone > 0) {
                downloadedFile?.let { ViewCacheSweeper(context.cacheDir, clock).touch(it) }
                finishVisible(finalRow)
                if (row.direction == TransferDirection.DOWN && row.purpose != TransferPurpose.SAVE_AS) enqueueCacheSweep()
            }
            ListenableWorker.Result.success()
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                val current = dao.get(row.accountId, row.id)
                if (current?.state == TransferState.RUNNING) {
                    dao.updateState(row.accountId, row.id, TransferState.QUEUED, current.bytesDone, null, clock())
                }
                notifier.cancelProgress(row.id)
            }
            throw error
        } catch (error: UnauthorizedException) {
            onUnauthorized(row.accountId)
            fail(row, error.message ?: "Authentication required")
            ListenableWorker.Result.failure()
        } catch (error: PreconditionFailedException) {
            fail(row, PRECONDITION_FAILED_MESSAGE)
            ListenableWorker.Result.failure()
        } catch (error: FilexApiException) {
            if (error.status >= 500 || error.status == 408 || error.status == 409) {
                requeue(row)
                ListenableWorker.Result.retry()
            } else {
                fail(row, error.message ?: "Server rejected the transfer")
                ListenableWorker.Result.failure()
            }
        } catch (error: IOException) {
            requeue(row)
            ListenableWorker.Result.retry()
        } catch (error: Exception) {
            fail(row, error.message ?: "Transfer failed")
            ListenableWorker.Result.failure()
        }
    }

    private suspend fun download(row: TransferRow, api: FilexApi): DownloadOutcome {
        val remote = RemotePath.parse(row.remotePath)
        val parent = api.list(remote.parent())
        val entry = parent.entries.firstOrNull { it.type == EntryType.FILE && it.path == remote }
            ?: throw IOException("The file is no longer on the server")
        val signature = TransferRepository.remoteSignature(entry.size, entry.lastModified)
        val temp = downloadTempFile(row)
        var resumeFrom = 0L
        if (row.remoteSig == signature) {
            resumeFrom = if (temp.isFile) temp.length() else 0L
        } else {
            temp.delete()
            dao.updateRemoteMetadata(row.accountId, row.id, entry.size, signature, clock())
        }
        if (resumeFrom < 0 || resumeFrom > entry.size) {
            temp.delete()
            resumeFrom = 0
        }

        val bytes = AtomicLong(resumeFrom)
        val reporter = progressReporter(row.copy(size = entry.size)) { value ->
            notifier.showProgress(row.copy(size = entry.size), value)
        }
        reporter.report(resumeFrom, force = true)
        if (entry.size == 0L) {
            temp.parentFile?.mkdirs()
            if (!temp.exists()) temp.createNewFile()
        } else if (resumeFrom < entry.size) {
            coroutineScope {
                val flusher = launch {
                    while (isActive) {
                        reporter.report(bytes.get())
                        delay(PROGRESS_FLUSH_MS)
                    }
                }
                try {
                    api.download(remote, entry.size, resumeFrom) { input ->
                        appendDownload(input, temp) { read -> bytes.addAndGet(read) }
                    }
                } finally {
                    flusher.cancel()
                }
            }
        }
        reporter.report(bytes.get(), force = true)
        if (bytes.get() != entry.size || temp.length() != entry.size) {
            throw IOException("download ended with ${temp.length()} of $entry.size bytes")
        }
        return installDownload(row, entry.lastModified, entry.size, temp)
    }

    private suspend fun upload(row: TransferRow, uploader: Uploader): Long {
        val remote = RemotePath.parse(row.remotePath)
        val dir = remote.parent()
        val prepared = uploadSourceFactory.prepare(row)
        val bytes = AtomicLong(0)
        val reporter = progressReporter(row) { value -> notifier.showProgress(row, value) }
        reporter.report(0, force = true)
        coroutineScope {
            val flusher = launch {
                while (isActive) {
                    reporter.report(bytes.get())
                    delay(PROGRESS_FLUSH_MS)
                }
            }
            try {
                uploader.upload(
                    dir = dir,
                    name = row.displayName,
                    source = prepared.source,
                    localId = prepared.localId,
                    mtime = prepared.mtime,
                    expect = row.expect,
                    bookmarks = bookmarks(row.accountId),
                ) { written -> bytes.set(written) }
            } finally {
                flusher.cancel()
            }
        }
        reporter.report(bytes.get(), force = true)
        prepared.cachedCopy?.delete()
        return prepared.source.size
    }

    private fun progressReporter(row: TransferRow, notify: (Long) -> Unit): TransferProgressReporter =
        TransferProgressReporter(dao, row.id, row, { bytes -> notify(bytes) }, clock)

    private fun appendDownload(input: InputStream, temp: File, progress: (Long) -> Unit) {
        temp.parentFile?.mkdirs()
        FileOutputStream(temp, true).channel.use { channel ->
            val output = Channels.newOutputStream(channel)
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) throw IOException("download stream made no progress")
                output.write(buffer, 0, read)
                progress(read.toLong())
            }
            output.flush()
            channel.force(true)
        }
    }

    private fun installDownload(row: TransferRow, remoteModified: Long, size: Long, temp: File): DownloadOutcome {
        return if (row.purpose == TransferPurpose.SAVE_AS) {
            val destination = Uri.parse(row.localUri)
            context.contentResolver.openOutputStream(destination, "wt")?.use { output ->
                temp.inputStream().use { it.copyTo(output) }
            } ?: throw IOException("cannot write the chosen document")
            temp.delete()
            DownloadOutcome(null, size)
        } else {
            val destination = File(row.localUri)
            destination.parentFile?.mkdirs()
            Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            if (remoteModified > 0) destination.setLastModified(remoteModified)
            DownloadOutcome(destination, size)
        }
    }

    private fun downloadTempFile(row: TransferRow): File {
        if (row.purpose == TransferPurpose.SAVE_AS) {
            return File(File(context.cacheDir, "save-as"), TransferFileNames.partialName(row.id))
        }
        val destination = File(row.localUri)
        return File(destination.parentFile ?: context.cacheDir, TransferFileNames.partialName(row.id))
    }

    private suspend fun finishVisible(row: TransferRow) {
        val opensOrShares = row.direction == TransferDirection.DOWN &&
            (row.purpose == TransferPurpose.OPEN ||
                row.purpose == TransferPurpose.OPEN_EXTERNAL ||
                row.purpose == TransferPurpose.SHARE)
        if (opensOrShares) {
            val file = File(row.localUri)
            if (file.isFile) {
                val action = if (row.purpose == TransferPurpose.SHARE) OpenFileAction.SHARE else OpenFileAction.VIEW
                val forceExternal = row.purpose == TransferPurpose.OPEN_EXTERNAL
                if (isForeground()) {
                    openFileBus.emit(
                        OpenFileRequest(file, row.mime, action, forceExternal = forceExternal),
                    )
                } else if (row.purpose == TransferPurpose.SHARE) {
                    notifier.showShareReady(row, file, row.mime)
                } else {
                    notifier.showOpenReady(row, file, row.mime)
                }
                return
            }
        }
        localNotifier.notifyTransferFinished(
            accountId = row.accountId,
            transferId = row.id,
            title = row.displayName,
            body = context.getString(
                if (row.direction == TransferDirection.UP) R.string.upload_finished else R.string.download_finished,
            ),
            target = notificationTarget(row),
        )
    }

    private fun notificationTarget(row: TransferRow): NotificationTarget? {
        val remote = runCatching { RemotePath.parse(row.remotePath) }.getOrNull() ?: return null
        return NotificationTarget(
            kind = NotificationTargetKind.FILE,
            storage = remote.storage,
            path = remote.rel,
            id = null,
        )
    }

    private suspend fun fail(row: TransferRow, message: String) {
        val current = dao.get(row.accountId, row.id)
        val bytesDone = current?.bytesDone ?: row.bytesDone
        val finished = row.copy(state = TransferState.FAILED, bytesDone = bytesDone, error = message, updatedAt = clock())
        dao.updateState(row.accountId, row.id, TransferState.FAILED, bytesDone, message, finished.updatedAt)
        notifier.cancelProgress(row.id)
        localNotifier.notifyTransferFailed(
            accountId = row.accountId,
            transferId = row.id,
            title = row.displayName,
            body = message,
            target = notificationTarget(row),
        )
    }

    private suspend fun requeue(row: TransferRow) {
        val current = dao.get(row.accountId, row.id)
        if (current?.state == TransferState.CANCELLED) return
        val bytesDone = current?.bytesDone ?: row.bytesDone
        dao.updateState(row.accountId, row.id, TransferState.QUEUED, bytesDone, null, clock())
        notifier.cancelProgress(row.id)
    }

    private fun foregroundInfo(row: TransferRow): ForegroundInfo {
        val notification = notifier.progressNotification(row, row.bytesDone)
        return ForegroundInfo(
            TransferNotifier.notificationId(row.id),
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    companion object {
        const val FOREGROUND_THRESHOLD_BYTES = 5L * 1024L * 1024L
        const val PRECONDITION_FAILED_MESSAGE = "The file changed on the server"
        private const val PROGRESS_FLUSH_MS = 200L
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
    }
}

data class DownloadOutcome(val file: File?, val size: Long)
