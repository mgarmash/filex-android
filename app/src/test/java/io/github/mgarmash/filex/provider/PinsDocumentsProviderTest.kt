package io.github.mgarmash.filex.provider

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import io.github.mgarmash.filex.data.db.BaselineRow
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import java.io.File
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class PinsDocumentsProviderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var filesDir: File
    private lateinit var backend: FakeBackend
    private lateinit var provider: TestProvider

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        filesDir = temporary.newFolder("files")
        backend = FakeBackend(filesDir)
        provider = TestProvider(backend)
        provider.attachInfo(
            context,
            ProviderInfo().apply {
                packageName = context.packageName
                authority = "${context.packageName}.documents"
                exported = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
                grantUriPermissions = true
                applicationInfo = context.applicationInfo
            },
        )
    }

    @Test
    fun rootsAreHiddenWhenSignedOut() {
        backend.signedIn = false

        provider.queryRoots(null).use { cursor ->
            assertEquals(0, cursor.count)
        }
    }

    @Test
    fun rootDescribesServerAndProviderCapabilities() {
        provider.queryRoots(null).use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(PinsDocumentsProvider.ROOT_ID, cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_ROOT_ID)))
            assertEquals(PinsDocumentsProvider.ROOT_DOCUMENT_ID, cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_DOCUMENT_ID)))
            assertEquals("filex – files.example.com", cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_TITLE)))
            val flags = cursor.getInt(cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_FLAGS))
            assertNotEquals(0, flags and DocumentsContract.Root.FLAG_SUPPORTS_CREATE)
            assertNotEquals(0, flags and DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD)
            assertEquals(0, flags and DocumentsContract.Root.FLAG_LOCAL_ONLY)
        }
    }

    @Test
    fun rootChildrenAreFolderAndFilePins() {
        val folderPin = addFolderPin()
        val filePin = addFilePin()

        val rows = readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.ROOT_DOCUMENT_ID, null, null as String?))

        assertEquals(2, rows.size)
        val folder = rows.single { it.id == PinsDocumentsProvider.documentId(folderPin, "") }
        assertEquals("docs", folder.displayName)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, folder.mimeType)
        val file = rows.single { it.id == PinsDocumentsProvider.documentId(filePin, "a.txt") }
        assertEquals("a.txt", file.displayName)
        assertNotEquals(DocumentsContract.Document.MIME_TYPE_DIR, file.mimeType)
    }

    @Test
    fun filePinRootFollowsTheSameAvailabilityFilter() {
        val pinId = addFilePin()
        val file = File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/notes/a.txt")
        file.setLastModified(2_000)
        val matching = "${file.length()}:${file.lastModified()}"

        fun rootNames(): List<String> =
            readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.ROOT_DOCUMENT_ID, null, null as String?))
                .map { it.displayName }

        assertTrue("a.txt" in rootNames())
        backend.baselines[pinId] = listOf(
            BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = "a.txt", localSig = "999:999", remoteSig = "999:999", isDir = false),
        )
        assertFalse("a.txt" in rootNames())
        backend.baselines[pinId] = listOf(
            BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = "a.txt", localSig = matching, remoteSig = matching, isDir = false),
        )
        assertTrue("a.txt" in rootNames())
    }

    @Test
    fun childDocumentsListAvailableAndLocalOnlyWorkingCopyEntries() {
        val pinId = addFolderPin()
        val root = folderRoot()
        val available = File(root, "available.txt").apply {
            writeText("available")
            setLastModified(1_000)
        }
        File(root, "new-local.txt").writeText("new")
        File(root, "stale.txt").writeText("edited")
        File(root, ".filex-part-partial").writeText("partial")
        File(root, "dir").mkdirs()
        backend.baselines[pinId] = listOf(
            baselineRow(pinId, "available.txt", available, isDir = false),
            BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = "stale.txt", localSig = "999:999", remoteSig = "999:999", isDir = false),
            BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = "missing.txt", localSig = "4:1000", remoteSig = "4:1000", isDir = false),
            BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = "dir", localSig = "dir", remoteSig = "dir", isDir = true),
        )

        val parentDocument = PinsDocumentsProvider.documentId(pinId, "")
        val cursor = provider.queryChildDocuments(parentDocument, null, null as String?)
        assertEquals(
            DocumentsContract.buildChildDocumentsUri("${context.packageName}.documents", parentDocument),
            cursor.notificationUri,
        )
        val rows = readDocuments(cursor)
        val names = rows.map { it.displayName }

        assertTrue("available.txt" in names)
        assertTrue("new-local.txt" in names)
        assertTrue("dir" in names)
        assertFalse("stale.txt" in names)
        assertFalse("missing.txt" in names)
        assertFalse(".filex-part-partial" in names)
    }

    @Test
    fun openForWriteThenCloseSchedulesPinSync() {
        val pinId = addFolderPin()
        File(folderRoot(), "edit.txt").writeText("before")

        val descriptor = provider.openDocument(PinsDocumentsProvider.documentId(pinId, "edit.txt"), "wt", null)
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
            output.write("after".toByteArray())
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(pinId), backend.scheduledSyncs)
        assertEquals("after", File(folderRoot(), "edit.txt").readText())
    }

    @Test
    fun openForReadDoesNotSchedulePinSync() {
        val pinId = addFolderPin()
        File(folderRoot(), "read.txt").writeText("content")

        val descriptor = provider.openDocument(PinsDocumentsProvider.documentId(pinId, "read.txt"), "r", null)
        val content = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            input.readBytes().decodeToString()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("content", content)
        assertTrue(backend.scheduledSyncs.isEmpty())
    }

    @Test
    fun createDocumentCreatesFilesAndDirectoriesInTheWorkingCopy() {
        val pinId = addFolderPin()
        val rootDocument = PinsDocumentsProvider.documentId(pinId, "")

        val dirId = provider.createDocument(rootDocument, DocumentsContract.Document.MIME_TYPE_DIR, "made")
        val fileId = provider.createDocument(dirId, "text/plain", "inside.txt")

        assertEquals(PinsDocumentsProvider.documentId(pinId, "made"), dirId)
        assertEquals(PinsDocumentsProvider.documentId(pinId, "made/inside.txt"), fileId)
        assertTrue(File(folderRoot(), "made").isDirectory)
        assertTrue(File(folderRoot(), "made/inside.txt").isFile)
        assertEquals(listOf(pinId, pinId), backend.scheduledSyncs)
    }

    @Test
    fun deleteDocumentDeletesWorkingCopyPathAndSchedulesSync() {
        val pinId = addFolderPin()
        val target = File(folderRoot(), "delete.txt").apply { writeText("gone") }

        provider.deleteDocument(PinsDocumentsProvider.documentId(pinId, "delete.txt"))

        assertFalse(target.exists())
        assertEquals(listOf(pinId), backend.scheduledSyncs)
    }

    @Test
    fun renameDocumentRenamesWorkingCopyPathAndSchedulesSync() {
        val pinId = addFolderPin()
        val oldFile = File(folderRoot(), "old.txt").apply { writeText("same bytes") }

        val newId = provider.renameDocument(PinsDocumentsProvider.documentId(pinId, "old.txt"), "new.txt")

        assertEquals(PinsDocumentsProvider.documentId(pinId, "new.txt"), newId)
        assertFalse(oldFile.exists())
        assertEquals("same bytes", File(folderRoot(), "new.txt").readText())
        assertEquals(listOf(pinId), backend.scheduledSyncs)
    }

    @Test
    fun documentIdsWithParentTraversalAreRejected() {
        val pinId = addFolderPin()
        File(folderRoot(), "safe.txt").writeText("safe")
        val invalidIds = listOf(
            "pin:$pinId:..",
            "pin:$pinId:../escape.txt",
            "pin:$pinId:nested/../../escape.txt",
        )

        for (id in invalidIds) {
            assertThrows(FileNotFoundException::class.java) { provider.queryDocument(id, null) }
            assertThrows(FileNotFoundException::class.java) { provider.openDocument(id, "r", null) }
        }
    }

    @Test
    fun childDocumentRelationshipFollowsThePinTree() {
        val pinId = addFolderPin()
        File(folderRoot(), "dir/file.txt").apply {
            parentFile?.mkdirs()
            writeText("nested")
        }
        val pinDocument = PinsDocumentsProvider.documentId(pinId, "")
        val dirDocument = PinsDocumentsProvider.documentId(pinId, "dir")
        val fileDocument = PinsDocumentsProvider.documentId(pinId, "dir/file.txt")

        assertTrue(provider.isChildDocument(PinsDocumentsProvider.ROOT_DOCUMENT_ID, pinDocument))
        assertTrue(provider.isChildDocument(pinDocument, dirDocument))
        assertTrue(provider.isChildDocument(dirDocument, fileDocument))
        assertFalse(provider.isChildDocument(fileDocument, dirDocument))
        assertFalse(provider.isChildDocument(dirDocument, dirDocument))
    }

    private fun addFolderPin(): Long {
        val pinId = 1L
        folderRoot().mkdirs()
        backend.pins += PinRow(accountId = LEGACY_ACCOUNT_ID, id = pinId, remotePath = "Files://docs", kind = PinKind.DIR, createdAt = 1L)
        return pinId
    }

    private fun addFilePin(): Long {
        val pinId = 2L
        val file = File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/notes/a.txt")
        file.parentFile?.mkdirs()
        file.writeText("file pin")
        backend.pins += PinRow(accountId = LEGACY_ACCOUNT_ID, id = pinId, remotePath = "Files://notes/a.txt", kind = PinKind.FILE, createdAt = 2L)
        return pinId
    }

    private fun folderRoot(): File = File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/docs")

    private fun baselineRow(pinId: Long, rel: String, file: File, isDir: Boolean): BaselineRow {
        val signature = if (isDir) "dir" else "${file.length()}:${file.lastModified()}"
        return BaselineRow(accountId = io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID, pinId = pinId, rel = rel, localSig = signature, remoteSig = signature, isDir = isDir)
    }

    private fun readDocuments(cursor: Cursor): List<QueriedDocument> = cursor.use {
        val rows = mutableListOf<QueriedDocument>()
        while (it.moveToNext()) {
            rows += QueriedDocument(
                id = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)),
                displayName = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)),
                mimeType = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)),
                flags = it.getInt(it.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_FLAGS)),
            )
        }
        rows
    }

    private data class QueriedDocument(
        val id: String,
        val displayName: String,
        val mimeType: String,
        val flags: Int,
    )

    private class TestProvider(private val testBackend: PinsDocumentsBackend) : PinsDocumentsProvider() {
        override fun createBackend(): PinsDocumentsBackend = testBackend
    }

    private class FakeBackend(override val filesDir: File) : PinsDocumentsBackend {
        var signedIn = true
        var url = "https://files.example.com/filex"
        var pins = listOf<PinRow>()
        var baselines = mutableMapOf<Long, List<BaselineRow>>()
        val scheduledSyncs = mutableListOf<Long>()

        override fun isSignedIn(): Boolean = signedIn
        override fun serverUrl(): String? = url
        override fun listPins(): List<PinRow> = pins
        override fun getPin(pinId: Long): PinRow? = pins.firstOrNull { it.id == pinId }
        override fun loadBaseline(pinId: Long): List<BaselineRow> = baselines[pinId].orEmpty()
        override fun scheduleSyncAfterEdit(pinId: Long) {
            scheduledSyncs += pinId
        }
    }
}
