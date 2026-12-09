package io.github.mgarmash.filex.work

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.upload.UploadBookmark
import io.github.mgarmash.filex.api.upload.UploadBookmarkStore
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.syncstore.SyncRunner
import io.github.mgarmash.filex.notify.FilexNotifier
import io.github.mgarmash.filex.provider.PinsDocumentsProvider
import io.github.mgarmash.filex.sync.AuthFailure
import io.github.mgarmash.filex.sync.RunMode
import io.github.mgarmash.filex.sync.fake.FakeRemoteFs
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class SyncPinWorkerTest {
    private lateinit var context: Context
    private lateinit var db: FilexDatabase
    private lateinit var filesDir: File
    private lateinit var remote: FakeRemoteFs
    private var unauthorizedReported = false

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        insertLegacyAccountPlaceholder(db)
        filesDir = File(context.cacheDir, "sync-worker-files-${System.nanoTime()}")
        filesDir.mkdirs()
        remote = FakeRemoteFs()
    }

    @After
    fun tearDown() {
        SyncPinWorker.executorFactory = null
        db.close()
        filesDir.deleteRecursively()
    }

    @Test
    fun successfulRunDownloadsAndFinishes() = runBlocking {
        remote.putFile("docs/a.txt", "alpha", 1_000)
        val pinId = insertPin()

        val result = worker(pinId).doWork()

        assertEquals(db.pinDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId)!!.statusDetail, ListenableWorker.Result.success(), result)
        assertEquals("alpha", File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/docs/a.txt").readText())
        assertTrue(db.baselineDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId) > 0)
        assertTrue(db.pinDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId)!!.localBytes > 0)
    }

    @Test
    fun completedRunNotifiesThePinsDocumentsChildrenUri() = runBlocking {
        remote.putFile("docs/a.txt", "alpha", 1_000)
        val pinId = insertPin()
        val expected = DocumentsContract.buildChildDocumentsUri(
            "${context.packageName}.documents",
            PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, ""),
        )
        val changes = mutableListOf<Uri>()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (uri != null) changes += uri
            }
        }
        context.contentResolver.registerContentObserver(expected, false, observer)
        try {
            worker(pinId).doWork()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            context.contentResolver.unregisterContentObserver(observer)
        }

        assertTrue(changes.contains(expected))
    }

    @Test
    fun ioFailureRetries() = runBlocking {
        remote.failOnCall(FakeRemoteFs.Operation.WALK, 1, IOException("server offline"))
        val pinId = insertPin()

        val result = worker(pinId).doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
    }

    @Test
    fun authFailureFailsAndFlipsAuthState() = runBlocking {
        remote.failOnCall(FakeRemoteFs.Operation.WALK, 1, AuthFailure())
        val pinId = insertPin()

        val result = worker(pinId).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertTrue(unauthorizedReported)
    }

    @Test
    fun cancellationMidRunLeavesCheckpoint() = runBlocking {
        for (index in 1..60) {
            remote.putFile("docs/file-%02d.txt".format(index), "body-$index", 1_000 + index.toLong())
        }
        val pinId = insertPin()
        SettingsStore(context).setTransfers(1)
        lateinit var job: Job
        remote.onNamedPoint = { point ->
            if (point == "download-complete:docs/file-55.txt") job.cancel()
        }
        val worker = worker(pinId)

        job = launch { worker.doWork() }
        joinAll(job)

        assertTrue(job.isCancelled)
        assertTrue("baseline rows=${db.baselineDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId)}", db.baselineDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId) > 0)
    }

    @Test
    fun rowAccountMismatchIsNoopSuccessAndNeverRunsAnotherAccount() = runBlocking {
        val pinId = insertPin()
        val wrongAccount = AccountId("00000000-0000-4000-8000-000000000002")

        val result = worker(pinId, wrongAccount).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(io.github.mgarmash.filex.data.db.PinStatus.IDLE, db.pinDao().get(LEGACY_ACCOUNT_ID, pinId)?.status)
    }

    @Test
    fun deletedPinIsNoopSuccess() = runBlocking {
        val result = worker(7_777_777L).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
    }

    private suspend fun insertPin(): Long {
        File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/docs").mkdirs()
        return db.pinDao().insert(
            PinRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, remotePath = "Files://docs", kind = PinKind.DIR, createdAt = 1L),
        )
    }

    private fun worker(pinId: Long, accountId: AccountId = LEGACY_ACCOUNT_ID): SyncPinWorker {
        val executor = newExecutor()
        SyncPinWorker.executorFactory = { executor }
        return TestListenableWorkerBuilder<SyncPinWorker>(context)
            .setInputData(workDataOf(SyncPinWorker.KEY_ACCOUNT_ID to accountId.value, SyncPinWorker.KEY_PIN_ID to pinId, SyncPinWorker.KEY_MODE to RunMode.MANUAL.name))
            .build()
    }

    private fun newExecutor(): SyncPinExecutor {
        val client = FilexClient(
            FilexClient.Config(
                baseUrl = "http://localhost/",
                tokenProvider = { "token" },
                userAgent = "filex-android/test",
                okHttp = OkHttpClient(),
            ),
        )
        val bookmarks = object : UploadBookmarkStore {
            private val rows = mutableMapOf<String, UploadBookmark>()
            override suspend fun find(key: String): UploadBookmark? = rows[key]
            override suspend fun save(bookmark: UploadBookmark) {
                rows[bookmark.key] = bookmark
            }
            override suspend fun delete(key: String) {
                rows.remove(key)
            }
        }
        unauthorizedReported = false
        return SyncPinExecutor(
            context = context,
            database = db,
            notifier = FilexNotifier(context, notificationsEnabled = { false }),
            runnerFactory = { _, listener ->
                SyncRunner(
                    filesDir = filesDir,
                    database = db,
                    api = client,
                    uploader = Uploader(client, "http://localhost/", stagedThreshold = 16, sleeper = {}),
                    bookmarks = bookmarks,
                    settings = SettingsStore(context),
                    listener = listener,
                    remoteOverride = remote,
                )
            },
            onUnauthorized = { unauthorizedReported = true },
        )
    }
}
