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
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.model.ServerAccount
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
        backend.accounts = listOf(
            DocumentsProviderAccount(
                account = serverAccount(
                    id = LEGACY_ACCOUNT_ID,
                    serverUrl = "https://files.example.com/filex",
                    email = "user@example.com",
                    username = "user",
                ),
                authenticationRequired = false,
            ),
        )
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
    fun rootsAreHiddenWhenThereAreNoAccounts() {
        backend.accounts = emptyList()

        provider.queryRoots(null).use { cursor ->
            assertEquals(0, cursor.count)
        }
    }

    @Test
    fun rootProjectionPublishesDistinctAccountsWithTitlesSummariesAndUnavailableState() {
        val first = serverAccount(
            id = ACCOUNT_A,
            serverUrl = "https://alpha.example.com/filex",
            email = "alice@example.com",
            username = "alice",
            displayName = "Work files",
        )
        val second = serverAccount(
            id = ACCOUNT_B,
            serverUrl = "https://beta.example.com",
            email = "bob@example.com",
            username = "bob",
        )
        backend.accounts = listOf(
            DocumentsProviderAccount(first, authenticationRequired = false),
            DocumentsProviderAccount(second, authenticationRequired = true),
        )

        val rows = readRoots(provider.queryRoots(null))

        assertEquals(2, rows.size)
        assertEquals(PinsDocumentsProvider.accountDocumentId(ACCOUNT_A), rows[0].id)
        assertEquals(PinsDocumentsProvider.accountDocumentId(ACCOUNT_B), rows[1].id)
        assertNotEquals(rows[0].id, rows[1].id)
        assertEquals("filex – Work files", rows[0].title)
        assertEquals("filex – beta.example.com", rows[1].title)
        assertTrue(rows[0].summary.contains("https://alpha.example.com/filex"))
        assertTrue(rows[0].summary.contains("alice@example.com"))
        assertTrue(rows[1].summary.contains("https://beta.example.com"))
        assertTrue(rows[1].summary.contains("bob@example.com"))
        assertTrue(rows[1].summary.contains("sign-in required"))
        for (row in rows) {
            assertNotEquals(0, row.flags and DocumentsContract.Root.FLAG_SUPPORTS_CREATE)
            assertNotEquals(0, row.flags and DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD)
            assertEquals(0, row.flags and DocumentsContract.Root.FLAG_LOCAL_ONLY)
        }
    }

    @Test
    fun canonicalDocumentIdsRoundTripDirectoryFileNestedAndEmptyRelativePaths() {
        val folderPin = addFolderPin()
        val filePin = addFilePin()
        File(folderRoot(), "nested/deep.txt").apply {
            parentFile?.mkdirs()
            writeText("nested")
        }
        File(folderRoot(), "nested/colon:name.txt").writeText("colon")
        val directoryRootId = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, folderPin, "")
        val nestedId = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, folderPin, "nested/deep.txt")
        val colonId = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, folderPin, "nested/colon:name.txt")
        val filePinId = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, filePin, "a.txt")

        assertEquals("pin:${LEGACY_ACCOUNT_ID.value}:$folderPin:", directoryRootId)
        assertEquals("pin:${LEGACY_ACCOUNT_ID.value}:$folderPin:nested/deep.txt", nestedId)
        assertEquals("pin:${LEGACY_ACCOUNT_ID.value}:$filePin:a.txt", filePinId)
        assertDocumentRoundTrip(directoryRootId)
        assertDocumentRoundTrip(nestedId)
        assertDocumentRoundTrip(colonId)
        assertDocumentRoundTrip(filePinId)
    }

    @Test
    fun rootChildrenAreAccountAwareFolderAndFilePins() {
        val folderPin = addFolderPin()
        val filePin = addFilePin()

        val rows = readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.accountDocumentId(LEGACY_ACCOUNT_ID), null, null as String?))

        assertEquals(2, rows.size)
        val folder = rows.single { it.id == PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, folderPin, "") }
        assertEquals("docs", folder.displayName)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, folder.mimeType)
        val file = rows.single { it.id == PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, filePin, "a.txt") }
        assertEquals("a.txt", file.displayName)
        assertNotEquals(DocumentsContract.Document.MIME_TYPE_DIR, file.mimeType)
        assertTrue(rows.all { it.id.startsWith("pin:${LEGACY_ACCOUNT_ID.value}:") })
    }

    @Test
    fun pinsFromAnotherAccountAreNotListedInThisAccountRoot() {
        backend.accounts = listOf(
            DocumentsProviderAccount(serverAccount(ACCOUNT_A, "https://alpha.example.com", "a@example.com", "alice"), authenticationRequired = false),
            DocumentsProviderAccount(serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"), authenticationRequired = false),
        )
        addFolderPin(pinId = 1, accountId = ACCOUNT_A)
        addFolderPin(pinId = 2, accountId = ACCOUNT_B)

        val firstRows = readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.accountDocumentId(ACCOUNT_A), null, null as String?))
        val secondRows = readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.accountDocumentId(ACCOUNT_B), null, null as String?))

        assertEquals(listOf(PinsDocumentsProvider.documentId(ACCOUNT_A, 1, "")), firstRows.map { it.id })
        assertEquals(listOf(PinsDocumentsProvider.documentId(ACCOUNT_B, 2, "")), secondRows.map { it.id })
    }

    @Test
    fun filePinRootFollowsTheSameAvailabilityFilter() {
        val pinId = addFilePin()
        val file = File(filesDir, "pins/${LEGACY_ACCOUNT_ID.value}/Files/notes/a.txt")
        file.setLastModified(2_000)
        val matching = "${file.length()}:${file.lastModified()}"

        fun rootNames(): List<String> =
            readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.accountDocumentId(LEGACY_ACCOUNT_ID), null, null as String?))
                .map { it.displayName }

        assertTrue("a.txt" in rootNames())
        backend.baselines[LEGACY_ACCOUNT_ID to pinId] = listOf(
            BaselineRow(accountId = LEGACY_ACCOUNT_ID, pinId = pinId, rel = "a.txt", localSig = "999:999", remoteSig = "999:999", isDir = false),
        )
        assertFalse("a.txt" in rootNames())
        backend.baselines[LEGACY_ACCOUNT_ID to pinId] = listOf(
            BaselineRow(accountId = LEGACY_ACCOUNT_ID, pinId = pinId, rel = "a.txt", localSig = matching, remoteSig = matching, isDir = false),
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
        backend.baselines[LEGACY_ACCOUNT_ID to pinId] = listOf(
            baselineRow(LEGACY_ACCOUNT_ID, pinId, "available.txt", available, isDir = false),
            BaselineRow(accountId = LEGACY_ACCOUNT_ID, pinId = pinId, rel = "stale.txt", localSig = "999:999", remoteSig = "999:999", isDir = false),
            BaselineRow(accountId = LEGACY_ACCOUNT_ID, pinId = pinId, rel = "missing.txt", localSig = "4:1000", remoteSig = "4:1000", isDir = false),
            BaselineRow(accountId = LEGACY_ACCOUNT_ID, pinId = pinId, rel = "dir", localSig = "dir", remoteSig = "dir", isDir = true),
        )

        val parentDocument = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "")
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
        assertTrue(rows.all { it.id.startsWith("pin:${LEGACY_ACCOUNT_ID.value}:$pinId:") })
    }

    @Test
    fun openForWriteThenCloseSchedulesAccountScopedPinSync() {
        val pinId = addFolderPin()
        File(folderRoot(), "edit.txt").writeText("before")

        val descriptor = provider.openDocument(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "edit.txt"), "wt", null)
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
            output.write("after".toByteArray())
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf(LEGACY_ACCOUNT_ID to pinId), backend.scheduledSyncs)
        assertEquals("after", File(folderRoot(), "edit.txt").readText())
    }

    @Test
    fun openForReadDoesNotSchedulePinSync() {
        val pinId = addFolderPin()
        File(folderRoot(), "read.txt").writeText("content")

        val content = readOpenDocument(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "read.txt"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals("content", content)
        assertTrue(backend.scheduledSyncs.isEmpty())
    }

    @Test
    fun createDocumentCreatesFilesAndDirectoriesInTheWorkingCopy() {
        val pinId = addFolderPin()
        val rootDocument = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "")

        val dirId = provider.createDocument(rootDocument, DocumentsContract.Document.MIME_TYPE_DIR, "made")
        val fileId = provider.createDocument(dirId, "text/plain", "inside.txt")

        assertEquals(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "made"), dirId)
        assertEquals(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "made/inside.txt"), fileId)
        assertTrue(File(folderRoot(), "made").isDirectory)
        assertTrue(File(folderRoot(), "made/inside.txt").isFile)
        assertEquals(listOf(LEGACY_ACCOUNT_ID to pinId, LEGACY_ACCOUNT_ID to pinId), backend.scheduledSyncs)
    }

    @Test
    fun createDocumentAtAnAccountRootIsRejected() {
        assertThrows(FileNotFoundException::class.java) {
            provider.createDocument(PinsDocumentsProvider.accountDocumentId(LEGACY_ACCOUNT_ID), "text/plain", "new.txt")
        }
    }

    @Test
    fun deleteDocumentDeletesWorkingCopyPathAndSchedulesSync() {
        val pinId = addFolderPin()
        val target = File(folderRoot(), "delete.txt").apply { writeText("gone") }

        provider.deleteDocument(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "delete.txt"))

        assertFalse(target.exists())
        assertEquals(listOf(LEGACY_ACCOUNT_ID to pinId), backend.scheduledSyncs)
    }

    @Test
    fun renameDocumentRenamesWorkingCopyPathSchedulesSyncAndReturnsCanonicalId() {
        val pinId = addFolderPin()
        val oldFile = File(folderRoot(), "old.txt").apply { writeText("same bytes") }

        val newId = provider.renameDocument(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "old.txt"), "new.txt")

        assertEquals(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "new.txt"), newId)
        assertFalse(oldFile.exists())
        assertEquals("same bytes", File(folderRoot(), "new.txt").readText())
        assertEquals(listOf(LEGACY_ACCOUNT_ID to pinId), backend.scheduledSyncs)
    }

    @Test
    fun legacyDocumentIdAliasResolvesMigratedPinAndRenameReturnsCanonicalId() {
        val pinId = addFolderPin()
        File(folderRoot(), "old.txt").writeText("legacy")
        File(folderRoot(), "colon:name.txt").writeText("legacy colon")
        val legacyId = "pin:$pinId:old.txt"

        assertEquals("legacy", readOpenDocument(legacyId))
        assertEquals("legacy colon", readOpenDocument("pin:$pinId:colon:name.txt"))
        val renamed = provider.renameDocument(legacyId, "new.txt")

        assertEquals(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "new.txt"), renamed)
        assertEquals("legacy", File(folderRoot(), "new.txt").readText())
    }

    @Test
    fun legacyDocumentIdAliasStillUsesTheOwningAccountWhenSeveralAccountsExist() {
        backend.accounts = listOf(
            DocumentsProviderAccount(serverAccount(LEGACY_ACCOUNT_ID, "https://legacy.example.com", "old@example.com", "old"), authenticationRequired = false),
            DocumentsProviderAccount(serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"), authenticationRequired = false),
        )
        val pinId = addFolderPin(accountId = LEGACY_ACCOUNT_ID)
        File(folderRoot(LEGACY_ACCOUNT_ID), "legacy.txt").writeText("legacy bytes")

        assertEquals("legacy bytes", readOpenDocument("pin:$pinId:legacy.txt"))
    }

    @Test
    fun legacyPinsRootIsAcceptedOnlyForASingleMigratedAccountAndNeverEmitted() {
        val pinId = addFolderPin()

        val rows = readDocuments(provider.queryChildDocuments(PinsDocumentsProvider.LEGACY_ROOT_DOCUMENT_ID, null, null as String?))

        assertEquals(listOf(PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "")), rows.map { it.id })
        backend.accounts = backend.accounts + DocumentsProviderAccount(
            serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"),
            authenticationRequired = false,
        )
        assertThrows(FileNotFoundException::class.java) {
            provider.queryChildDocuments(PinsDocumentsProvider.LEGACY_ROOT_DOCUMENT_ID, null, null as String?)
        }
        provider.queryRoots(null).use { cursor ->
            while (cursor.moveToNext()) {
                assertNotEquals(
                    PinsDocumentsProvider.LEGACY_ROOT_DOCUMENT_ID,
                    cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_ROOT_ID)),
                )
            }
        }
    }

    @Test
    fun legacyAliasFailsClosedWhenPinIsAbsentOrAmbiguous() {
        assertThrows(FileNotFoundException::class.java) {
            provider.queryDocument("pin:999:missing.txt", null)
        }

        backend.accounts = listOf(
            DocumentsProviderAccount(serverAccount(ACCOUNT_A, "https://alpha.example.com", "a@example.com", "alice"), authenticationRequired = false),
            DocumentsProviderAccount(serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"), authenticationRequired = false),
        )
        backend.pins += PinRow(accountId = ACCOUNT_A, id = 7, remotePath = "Files://docs", kind = PinKind.DIR, createdAt = 1L)
        backend.pins += PinRow(accountId = ACCOUNT_B, id = 7, remotePath = "Files://docs", kind = PinKind.DIR, createdAt = 1L)

        assertThrows(FileNotFoundException::class.java) {
            provider.queryDocument("pin:7:file.txt", null)
        }
    }

    @Test
    fun identicalPinnedPathsInTwoAccountsOpenTheirOwnMirrorBytes() {
        backend.accounts = listOf(
            DocumentsProviderAccount(serverAccount(ACCOUNT_A, "https://alpha.example.com", "a@example.com", "alice"), authenticationRequired = false),
            DocumentsProviderAccount(serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"), authenticationRequired = false),
        )
        addFolderPin(pinId = 10, accountId = ACCOUNT_A, remotePath = "Files://shared")
        addFolderPin(pinId = 11, accountId = ACCOUNT_B, remotePath = "Files://shared")
        File(folderRoot(ACCOUNT_A, "shared"), "same.txt").writeText("alpha bytes")
        File(folderRoot(ACCOUNT_B, "shared"), "same.txt").writeText("beta bytes")

        val alpha = readOpenDocument(PinsDocumentsProvider.documentId(ACCOUNT_A, 10, "same.txt"))
        val beta = readOpenDocument(PinsDocumentsProvider.documentId(ACCOUNT_B, 11, "same.txt"))

        assertEquals("alpha bytes", alpha)
        assertEquals("beta bytes", beta)
    }

    @Test
    fun deletingOneAccountRemovesItsRootAndDocumentsWithoutTouchingTheOther() {
        backend.accounts = listOf(
            DocumentsProviderAccount(serverAccount(ACCOUNT_A, "https://alpha.example.com", "a@example.com", "alice"), authenticationRequired = false),
            DocumentsProviderAccount(serverAccount(ACCOUNT_B, "https://beta.example.com", "b@example.com", "bob"), authenticationRequired = false),
        )
        addFolderPin(pinId = 10, accountId = ACCOUNT_A, remotePath = "Files://shared")
        addFolderPin(pinId = 11, accountId = ACCOUNT_B, remotePath = "Files://shared")
        File(folderRoot(ACCOUNT_A, "shared"), "same.txt").writeText("alpha bytes")
        File(folderRoot(ACCOUNT_B, "shared"), "same.txt").writeText("beta bytes")
        val removedDocument = PinsDocumentsProvider.documentId(ACCOUNT_A, 10, "same.txt")

        backend.accounts = backend.accounts.filter { it.account.id == ACCOUNT_B }
        backend.pins = backend.pins.filter { it.accountId == ACCOUNT_B }

        assertEquals(listOf(PinsDocumentsProvider.accountDocumentId(ACCOUNT_B)), readRoots(provider.queryRoots(null)).map { it.id })
        assertThrows(FileNotFoundException::class.java) { provider.queryDocument(removedDocument, null) }
        assertThrows(FileNotFoundException::class.java) { provider.openDocument(removedDocument, "r", null) }
        assertEquals("beta bytes", readOpenDocument(PinsDocumentsProvider.documentId(ACCOUNT_B, 11, "same.txt")))
    }

    @Test
    fun traversalAbsoluteEncodedAndMalformedDocumentIdsNeverEscapeTheMirror() {
        val pinId = addFolderPin()
        File(folderRoot(), "safe.txt").writeText("safe")
        File(temporary.root, "outside.txt").writeText("outside")
        val account = LEGACY_ACCOUNT_ID.value
        val invalidIds = listOf(
            "pin:$account:$pinId:..",
            "pin:$account:$pinId:../escape.txt",
            "pin:$account:$pinId:nested/../../escape.txt",
            "pin:$account:$pinId:/absolute.txt",
            "pin:$account:$pinId:nested//empty.txt",
            "pin:$account:$pinId:nested/./empty.txt",
            "pin:$account:$pinId:%2e%2e%2foutside.txt",
            "pin:$account:$pinId:%2Foutside.txt",
            "pin:not-an-account:$pinId:safe.txt",
            "pin:$account:not-a-pin:safe.txt",
            "pin:$account:0:safe.txt",
            "pin:$account:$pinId",
            "pin:$pinId:../escape.txt",
        )

        for (id in invalidIds) {
            assertThrows(id, FileNotFoundException::class.java) { provider.queryDocument(id, null) }
            assertThrows(id, FileNotFoundException::class.java) { provider.openDocument(id, "r", null) }
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun syncFinishedNotifiesAccountAwareChildrenUris() {
        val folderPinId = addFolderPin()
        val filePinId = addFilePin()
        val folderPin = backend.pins.first { it.id == folderPinId }
        val filePin = backend.pins.first { it.id == filePinId }

        PinsDocumentsProvider.notifySyncFinished(context, folderPin)
        PinsDocumentsProvider.notifySyncFinished(context, filePin)

        val authority = "${context.packageName}.documents"
        val notified = Shadows.shadowOf(context.contentResolver).notifiedUris.map { it.uri }
        assertTrue(
            DocumentsContract.buildChildDocumentsUri(
                authority,
                PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, folderPinId, ""),
            ) in notified,
        )
        assertTrue(
            DocumentsContract.buildChildDocumentsUri(
                authority,
                PinsDocumentsProvider.accountDocumentId(LEGACY_ACCOUNT_ID),
            ) in notified,
        )
    }

    @Test
    fun childDocumentRelationshipFollowsThePinTreeOnlyWithinOneAccount() {
        val pinId = addFolderPin()
        File(folderRoot(), "dir/file.txt").apply {
            parentFile?.mkdirs()
            writeText("nested")
        }
        val accountRoot = PinsDocumentsProvider.accountDocumentId(LEGACY_ACCOUNT_ID)
        val pinDocument = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "")
        val dirDocument = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "dir")
        val fileDocument = PinsDocumentsProvider.documentId(LEGACY_ACCOUNT_ID, pinId, "dir/file.txt")

        assertTrue(provider.isChildDocument(accountRoot, pinDocument))
        assertTrue(provider.isChildDocument(pinDocument, dirDocument))
        assertTrue(provider.isChildDocument(dirDocument, fileDocument))
        assertFalse(provider.isChildDocument(fileDocument, dirDocument))
        assertFalse(provider.isChildDocument(dirDocument, dirDocument))
        assertFalse(provider.isChildDocument(PinsDocumentsProvider.accountDocumentId(ACCOUNT_B), pinDocument))
    }

    private fun assertDocumentRoundTrip(documentId: String) {
        provider.queryDocument(documentId, null).use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(documentId, cursor.getString(cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)))
        }
    }

    private fun readOpenDocument(documentId: String): String {
        val descriptor = provider.openDocument(documentId, "r", null)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
            input.readBytes().decodeToString()
        }
    }

    private fun addFolderPin(
        pinId: Long = 1L,
        accountId: AccountId = LEGACY_ACCOUNT_ID,
        remotePath: String = "Files://docs",
    ): Long {
        folderRoot(accountId, remotePath.removePrefix("Files://")).mkdirs()
        backend.pins += PinRow(accountId = accountId, id = pinId, remotePath = remotePath, kind = PinKind.DIR, createdAt = pinId)
        return pinId
    }

    private fun addFilePin(
        pinId: Long = 2L,
        accountId: AccountId = LEGACY_ACCOUNT_ID,
    ): Long {
        val file = File(filesDir, "pins/${accountId.value}/Files/notes/a.txt")
        file.parentFile?.mkdirs()
        file.writeText("file pin")
        backend.pins += PinRow(accountId = accountId, id = pinId, remotePath = "Files://notes/a.txt", kind = PinKind.FILE, createdAt = pinId)
        return pinId
    }

    private fun folderRoot(accountId: AccountId = LEGACY_ACCOUNT_ID, remoteRel: String = "docs"): File =
        File(filesDir, "pins/${accountId.value}/Files/$remoteRel")

    private fun baselineRow(accountId: AccountId, pinId: Long, rel: String, file: File, isDir: Boolean): BaselineRow {
        val signature = if (isDir) "dir" else "${file.length()}:${file.lastModified()}"
        return BaselineRow(accountId = accountId, pinId = pinId, rel = rel, localSig = signature, remoteSig = signature, isDir = isDir)
    }

    private fun serverAccount(
        id: AccountId,
        serverUrl: String,
        email: String,
        username: String,
        displayName: String? = null,
    ): ServerAccount = ServerAccount(
        id = id,
        serverUrl = serverUrl,
        userId = 42L,
        email = email,
        username = username,
        locale = null,
        displayName = displayName,
        serverInfo = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )

    private fun readRoots(cursor: Cursor): List<QueriedRoot> = cursor.use {
        val rows = mutableListOf<QueriedRoot>()
        while (it.moveToNext()) {
            rows += QueriedRoot(
                id = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_ROOT_ID)),
                title = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_TITLE)),
                summary = it.getString(it.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_SUMMARY)),
                flags = it.getInt(it.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_FLAGS)),
            )
        }
        rows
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

    private data class QueriedRoot(
        val id: String,
        val title: String,
        val summary: String,
        val flags: Int,
    )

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
        var accounts = listOf<DocumentsProviderAccount>()
        var pins = listOf<PinRow>()
        var baselines = mutableMapOf<Pair<AccountId, Long>, List<BaselineRow>>()
        val scheduledSyncs = mutableListOf<Pair<AccountId, Long>>()

        override fun listAccounts(): List<DocumentsProviderAccount> = accounts
        override fun listPins(accountId: AccountId): List<PinRow> = pins.filter { it.accountId == accountId }
        override fun getPin(accountId: AccountId, pinId: Long): PinRow? =
            pins.firstOrNull { it.accountId == accountId && it.id == pinId }
        override fun findPinsByIdAnyAccount(pinId: Long): List<PinRow> = pins.filter { it.id == pinId }
        override fun loadBaseline(accountId: AccountId, pinId: Long): List<BaselineRow> =
            baselines[accountId to pinId].orEmpty()
        override fun scheduleSyncAfterEdit(accountId: AccountId, pinId: Long) {
            scheduledSyncs += accountId to pinId
        }
    }

    private companion object {
        val ACCOUNT_A = AccountId("11111111-1111-4111-8111-111111111111")
        val ACCOUNT_B = AccountId("22222222-2222-4222-8222-222222222222")
    }
}
