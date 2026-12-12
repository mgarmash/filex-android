package io.github.mgarmash.filex.work

import android.content.Context
import androidx.room.Room
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.upload.UploadBookmark
import io.github.mgarmash.filex.api.upload.UploadBookmarkStore
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.RoomUploadBookmarkStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.notify.FilexNotifier
import io.github.mgarmash.filex.notify.TransferNotifier
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TransferWorkerTest {
    private lateinit var context: Context
    private lateinit var db: FilexDatabase
    private lateinit var fakeServer: FakeTransferServer
    private var unauthorizedReported = false

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        insertLegacyAccountPlaceholder(db)
        fakeServer = FakeTransferServer()
        fakeServer.start()
    }

    @After
    fun tearDown() {
        TransferWorker.executorFactory = null
        db.close()
        fakeServer.shutdown()
    }

    @Test
    fun downloadToViewCacheWithMockWebServer() = runTest {
        fakeServer.fileBytes = byteArrayOf(1, 2, 3, 4, 5)
        val destination = File(context.cacheDir, "worker-test-open-${System.nanoTime()}/file.bin")
        val id = insertDownload(destination)
        val worker = worker(id, newExecutor())

        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), destination.readBytes())
        val row = db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)!!
        assertEquals(TransferState.DONE, row.state)
        assertEquals(5L, row.bytesDone)
        assertEquals("bytes=0-", fakeServer.downloadRanges.single())
    }

    @Test
    fun downloadResumesExistingPartialWhenRemoteSignatureIsUnchanged() = runTest {
        fakeServer.fileBytes = "hello".toByteArray()
        val destination = File(context.cacheDir, "worker-test-resume-${System.nanoTime()}/file.bin")
        val id = insertDownload(destination)
        destination.parentFile?.mkdirs()
        File(destination.parentFile, TransferFileNames.partialName(id)).writeBytes("he".toByteArray())

        val result = worker(id, newExecutor()).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals("hello", destination.readText())
        assertEquals("bytes=2-", fakeServer.downloadRanges.single())
        assertEquals(TransferState.DONE, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)
    }

    @Test
    fun shareDownloadEmitsShareRequestWhenForeground() = runTest {
        fakeServer.fileBytes = byteArrayOf(1, 2, 3, 4, 5)
        val destination = File(context.cacheDir, "worker-test-share-${System.nanoTime()}/file.bin")
        val id = insertDownload(destination, TransferPurpose.SHARE)
        val bus = OpenFileBus()
        val requestJob = async { bus.requests.first() }

        val result = worker(id, newExecutor(openFileBus = bus, isForeground = { true })).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        val request = requestJob.await()
        assertEquals(OpenFileAction.SHARE, request.action)
        assertEquals(destination.absolutePath, request.file.absolutePath)
        assertEquals("application/octet-stream", request.mimeType)
    }

    @Test
    fun openExternalDownloadEmitsForceExternalRequestWhenForeground() = runTest {
        fakeServer.fileBytes = byteArrayOf(1, 2, 3, 4, 5)
        val destination = File(context.cacheDir, "worker-test-external-${System.nanoTime()}/file.txt")
        val id = insertDownload(destination, TransferPurpose.OPEN_EXTERNAL)
        val bus = OpenFileBus()
        val requestJob = async { bus.requests.first() }

        val result = worker(id, newExecutor(openFileBus = bus, isForeground = { true })).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        val request = requestJob.await()
        assertEquals(OpenFileAction.VIEW, request.action)
        assertEquals(true, request.forceExternal)
        assertEquals(destination.absolutePath, request.file.absolutePath)
    }

    @Test
    fun uploadMultipartCompletesAndDeletesNoBookmarkBecauseNoneIsNeeded() = runTest {
        val source = File(context.cacheDir, "multipart-${System.nanoTime()}.bin")
        source.writeBytes(byteArrayOf(9, 8, 7))
        val id = insertUpload(source)

        val result = worker(id, newExecutor()).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, fakeServer.multipartCalls)
        assertTrue(fakeServer.putRanges.isEmpty())
        assertEquals(TransferState.DONE, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)
        assertEquals(0L, db.uploadBookmarkDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID))
    }

    @Test
    fun stagedUploadProcessDeathThenRecreatedWorkerResumesFromServerOffset() = runTest {
        val source = File(context.cacheDir, "staged-${System.nanoTime()}.bin")
        source.writeBytes(ByteArray(10) { (it + 1).toByte() })
        val id = insertUpload(source)
        val realBookmarks = RoomUploadBookmarkStore(db.uploadBookmarkDao(), io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID)
        lateinit var firstJob: Job
        val cancellingBookmarks = object : UploadBookmarkStore {
            override suspend fun find(key: String): UploadBookmark? = realBookmarks.find(key)
            override suspend fun save(bookmark: UploadBookmark) {
                realBookmarks.save(bookmark)
                if (bookmark.offset == 4L) firstJob.cancel()
            }
            override suspend fun delete(key: String) = realBookmarks.delete(key)
        }

        val firstWorker = worker(id, newExecutor(cancellingBookmarks))
        firstJob = launch { firstWorker.doWork() }
        joinAll(firstJob)

        assertEquals(listOf(0L to 3L), fakeServer.putRanges)
        assertEquals(1L, db.uploadBookmarkDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID))
        val legacyDigest = sha256Hex("${FilexClient.normalizeBaseUrl(fakeServer.url())}|Files://docs/a.bin|${source.absolutePath}")
        assertNotNull(db.uploadBookmarkDao().find(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, legacyDigest))
        assertNull(db.uploadBookmarkDao().find(AccountId("00000000-0000-4000-8000-000000000002"), legacyDigest))
        assertEquals(TransferState.QUEUED, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)

        val secondWorker = worker(id, newExecutor(realBookmarks))
        val result = secondWorker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf(0L to 3L, 4L to 7L, 8L to 9L), fakeServer.putRanges)
        assertEquals(0L, db.uploadBookmarkDao().count(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID))
        assertEquals(TransferState.DONE, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)
        assertEquals(10L, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.bytesDone)
    }

    @Test
    fun unauthorizedDownloadFailsAndFlipsAuthState() = runTest {
        fakeServer.unauthorized = true
        val destination = File(context.cacheDir, "worker-test-auth-${System.nanoTime()}/file.bin")
        val id = insertDownload(destination)

        val result = worker(id, newExecutor()).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(TransferState.FAILED, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)
        assertTrue(unauthorizedReported)
    }

    @Test
    fun rowAccountMismatchIsNoopSuccessAndDoesNotTouchTheServer() = runTest {
        val destination = File(context.cacheDir, "worker-test-mismatch-${System.nanoTime()}/file.bin")
        val id = insertDownload(destination)
        val wrongAccount = AccountId("00000000-0000-4000-8000-000000000002")

        val result = worker(id, newExecutor(), wrongAccount).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(TransferState.QUEUED, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, id)?.state)
        assertTrue(fakeServer.downloadRanges.isEmpty())
    }

    @Test
    fun deletedTransferIsNoopSuccess() = runTest {
        val result = worker(8_888_888L, newExecutor()).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun transfersWithTheSameRemotePathInDifferentAccountsUseTheirOwnServerAndToken() = runTest {
        fakeServer.fileBytes = byteArrayOf(1, 2, 3, 4, 5)
        val otherServer = FakeTransferServer()
        otherServer.fileBytes = byteArrayOf(5, 4, 3, 2, 1)
        otherServer.start()
        try {
            val otherAccount = AccountId("00000000-0000-4000-8000-000000000002")
            insertAccount(otherAccount, otherServer.url())
            val legacyDestination = File(context.cacheDir, "worker-test-account-a-${System.nanoTime()}/file.bin")
            val otherDestination = File(context.cacheDir, "worker-test-account-b-${System.nanoTime()}/file.bin")
            val legacyId = insertDownload(legacyDestination)
            val otherId = insertDownload(otherDestination, accountId = otherAccount)
            val executor = newExecutor(
                serverForAccount = { accountId -> if (accountId == otherAccount) otherServer else fakeServer },
            )

            val legacyResult = worker(legacyId, executor).doWork()
            val otherResult = worker(otherId, executor, otherAccount).doWork()

            assertEquals(ListenableWorker.Result.success(), legacyResult)
            assertEquals(ListenableWorker.Result.success(), otherResult)
            assertArrayEquals(fakeServer.fileBytes, legacyDestination.readBytes())
            assertArrayEquals(otherServer.fileBytes, otherDestination.readBytes())
            assertEquals(TransferState.DONE, db.transferDao().get(io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, legacyId)?.state)
            assertEquals(TransferState.DONE, db.transferDao().get(otherAccount, otherId)?.state)
            assertEquals(listOf("bytes=0-"), fakeServer.downloadRanges)
            assertEquals(listOf("bytes=0-"), otherServer.downloadRanges)
            assertTrue(fakeServer.authorizationHeaders.isNotEmpty())
            assertTrue(fakeServer.authorizationHeaders.all { it == "Bearer legacy-token" })
            assertTrue(otherServer.authorizationHeaders.isNotEmpty())
            assertTrue(otherServer.authorizationHeaders.all { it == "Bearer other-token" })
        } finally {
            otherServer.shutdown()
        }
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun insertAccount(accountId: AccountId, serverUrl: String) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT OR IGNORE INTO accounts " +
                "(id, server_url, user_id, email, username, locale, display_name, server_info_json, server_info_fetched_at, created_at, last_used_at) " +
                "VALUES (?, ?, 1, '', '', NULL, NULL, NULL, NULL, 0, 0)",
            arrayOf(accountId.value, serverUrl),
        )
    }

    private suspend fun insertDownload(
        destination: File,
        purpose: TransferPurpose = TransferPurpose.USER,
        accountId: AccountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
    ): Long = db.transferDao().insert(
        TransferRow(

            accountId = accountId,
            direction = TransferDirection.DOWN,
            remotePath = "Files://docs/file.bin",
            localUri = destination.absolutePath,
            displayName = "file.bin",
            size = 5,
            bytesDone = 0,
            state = TransferState.QUEUED,
            error = null,
            createdAt = 1,
            updatedAt = 1,
            workId = null,
            purpose = purpose,
            mime = "application/octet-stream",
            remoteSig = "5:20",
        ),
    )

    private suspend fun insertUpload(
        source: File,
        accountId: AccountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID,
    ): Long = db.transferDao().insert(
        TransferRow(

            accountId = accountId,
            direction = TransferDirection.UP,
            remotePath = "Files://docs/a.bin",
            localUri = source.absolutePath,
            displayName = "a.bin",
            size = source.length(),
            bytesDone = 0,
            state = TransferState.QUEUED,
            error = null,
            createdAt = 1,
            updatedAt = 1,
            workId = null,
            purpose = TransferPurpose.USER,
            mime = "application/octet-stream",
            remoteSig = null,
        ),
    )

    private fun newExecutor(
        bookmarks: UploadBookmarkStore = RoomUploadBookmarkStore(db.uploadBookmarkDao(), io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID),
        openFileBus: OpenFileBus = OpenFileBus(),
        isForeground: () -> Boolean = { false },
        serverForAccount: (AccountId) -> FakeTransferServer = { fakeServer },
    ): TransferExecutor {
        fun connection(accountId: io.github.mgarmash.filex.model.AccountId): ServerConnection {
            val server = serverForAccount(accountId)
            val token = if (accountId == io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID) "legacy-token" else "other-token"
            val api = FilexClient(
                FilexClient.Config(
                    baseUrl = server.url(),
                    tokenProvider = { token },
                    userAgent = "filex-android/test (Android test)",
                    okHttp = OkHttpClient(),
                ),
            )
            return ServerConnection(
                accountId = accountId,
                api = api,
                uploader = Uploader(api, server.url(), stagedThreshold = 4, sleeper = {}),
                baseUrl = server.url(),
            )
        }
        unauthorizedReported = false
        return TransferExecutor(
            context = context,
            database = db,
            connectionFactory = object : ServerConnectionProvider {
                override suspend fun connection(accountId: io.github.mgarmash.filex.model.AccountId): ServerConnection? = connection(accountId)
            },
            bookmarks = { bookmarks },
            notifier = TransferNotifier(context),
            localNotifier = FilexNotifier(context, notificationsEnabled = { false }),
            openFileBus = openFileBus,
            onUnauthorized = { unauthorizedReported = true },
            enqueueCacheSweep = {},
            isForeground = isForeground,
        )
    }

    private fun worker(id: Long, executor: TransferExecutor, accountId: AccountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID): TransferWorker {
        TransferWorker.executorFactory = { executor }
        return TestListenableWorkerBuilder<TransferWorker>(context)
            .setInputData(workDataOf(TransferWorker.KEY_ACCOUNT_ID to accountId.value, TransferWorker.KEY_TRANSFER_ID to id))
            .build()
    }
}

private class FakeTransferServer(
    private val chunkSize: Long = 4,
) {
    private val server = MockWebServer()
    private val sessions = mutableMapOf<String, FakeSession>()
    private var nextUpload = 0
    private val ranges = mutableListOf<Pair<Long, Long>>()
    private val downloadRangeHeaders = mutableListOf<String>()
    private val authHeaders = mutableListOf<String?>()
    private var multipart = 0

    var fileBytes: ByteArray = byteArrayOf(1, 2, 3, 4, 5)
    var unauthorized = false

    val putRanges: List<Pair<Long, Long>>
        get() = synchronized(ranges) { ranges.toList() }
    val downloadRanges: List<String>
        get() = synchronized(downloadRangeHeaders) { downloadRangeHeaders.toList() }
    val authorizationHeaders: List<String?>
        get() = synchronized(authHeaders) { authHeaders.toList() }
    val multipartCalls: Int
        get() = synchronized(this) { multipart }

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = handle(request)
        }
    }

    fun start() = server.start()
    fun shutdown() = server.shutdown()
    fun url(): String = server.url("/").toString()

    private fun handle(request: RecordedRequest): MockResponse {
        synchronized(authHeaders) { authHeaders += request.getHeader("Authorization") }
        if (unauthorized) return json(401, """{"error":"unauthorized"}""")
        val url = request.requestUrl ?: return json(404, """{"error":"no url"}""")
        val path = url.encodedPath
        return when {
            path == "/api/files/manager" && url.queryParameter("action") == "index" -> listing()
            path == "/api/files/manager" && url.queryParameter("action") == "download" -> download(request)
            path == "/api/files/manager" && url.queryParameter("action") == "upload" -> multipart(request)
            path == "/api/files/upload/begin" -> begin(request)
            path.startsWith("/api/files/upload/") && path.endsWith("/commit") -> commit(path)
            path.startsWith("/api/files/upload/") -> session(request, path)
            path.startsWith("/api/files/ops/") -> json(200, """{"id":7,"kind":"upload","status":"ok","total":1,"done":1,"failed":0}""")
            else -> json(404, """{"error":"no route"}""")
        }
    }

    private fun listing(): MockResponse = json(
        200,
        """{"read_only":false,"files":[{"path":"Files://docs/file.bin","basename":"file.bin","type":"file","size":${fileBytes.size},"last_modified":20,"id":1,"mime_type":"application/octet-stream"}]}""",
    )

    private fun download(request: RecordedRequest): MockResponse {
        val range = request.getHeader("Range").orEmpty()
        synchronized(downloadRangeHeaders) { downloadRangeHeaders += range }
        val start = range.removePrefix("bytes=").removeSuffix("-").toLongOrNull() ?: 0L
        if (start >= fileBytes.size) {
            return MockResponse().setResponseCode(416).setHeader("Content-Range", "bytes */${fileBytes.size}")
        }
        val body = fileBytes.copyOfRange(start.toInt(), fileBytes.size)
        return MockResponse()
            .setResponseCode(206)
            .setHeader("Content-Range", "bytes $start-${fileBytes.size - 1}/${fileBytes.size}")
            .setBody(okio.Buffer().write(body))
    }

    private fun multipart(request: RecordedRequest): MockResponse {
        request.body.readByteArray()
        synchronized(this) { multipart++ }
        return json(200, """{"files":[{"path":"Files://docs/a.bin","basename":"a.bin","type":"file","size":3,"last_modified":20,"id":88}]}""")
    }

    private fun begin(request: RecordedRequest): MockResponse {
        val text = request.body.readUtf8()
        val size = Regex("\\\"size\\\":(\\d+)").find(text)?.groupValues?.get(1)?.toLong() ?: 0L
        val id = synchronized(this) {
            nextUpload++
            "upload-$nextUpload"
        }
        sessions[id] = FakeSession(size)
        return json(200, """{"id":"$id","chunk_size":$chunkSize,"offset":0,"total_size":$size,"state":"staging"}""")
    }

    private fun session(request: RecordedRequest, path: String): MockResponse {
        val id = path.removePrefix("/api/files/upload/")
        val session = sessions[id] ?: return json(404, """{"error":"upload not found"}""")
        return when (request.method) {
            "GET" -> status(session)
            "PUT" -> put(request, session)
            else -> json(405, """{"error":"method"}""")
        }
    }

    private fun put(request: RecordedRequest, session: FakeSession): MockResponse {
        val range = request.getHeader("Content-Range").orEmpty()
        val match = Regex("bytes (\\d+)-(\\d+)/(\\d+)").find(range) ?: return json(400, """{"error":"bad range"}""")
        val start = match.groupValues[1].toLong()
        val end = match.groupValues[2].toLong()
        val bytes = request.body.readByteArray()
        synchronized(ranges) { ranges += start to end }
        session.parts[start] = bytes
        return status(session)
    }

    private fun commit(path: String): MockResponse {
        val id = path.removePrefix("/api/files/upload/").removeSuffix("/commit")
        val session = sessions[id] ?: return json(404, """{"error":"upload not found"}""")
        if (session.offset(chunkSize) < session.total) return json(409, """{"error":"incomplete"}""")
        return json(202, """{"op_id":7,"node_id":99,"path":"Files://docs/a.bin","transfer_state":"staged"}""")
    }

    private fun status(session: FakeSession): MockResponse {
        val offset = session.offset(chunkSize)
        return json(200, """{"id":"x","offset":$offset,"received":$offset,"total_size":${session.total},"chunk_size":$chunkSize,"state":"staging","complete":${offset == session.total}}""")
    }

    private fun json(code: Int, body: String): MockResponse = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private class FakeSession(val total: Long) {
        val parts = sortedMapOf<Long, ByteArray>()
        fun offset(chunkSize: Long): Long {
            var expected = 0L
            var offset = 0L
            while (true) {
                val part = parts[expected] ?: return offset
                offset += part.size
                expected += chunkSize
            }
        }
    }
}
