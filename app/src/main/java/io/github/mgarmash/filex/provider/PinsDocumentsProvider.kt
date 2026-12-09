package io.github.mgarmash.filex.provider

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.syncstore.SyncRunner
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.open.OpenFileMimeTypes
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.Locale

open class PinsDocumentsProvider : DocumentsProvider() {
    private val backend by lazy { createBackend() }

    internal open fun createBackend(): PinsDocumentsBackend =
        ContainerPinsDocumentsBackend(requireNotNull(context))

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val columns = projection ?: DEFAULT_ROOT_PROJECTION
        val cursor = MatrixCursor(columns)
        cursor.setNotificationUri(
            requireNotNull(context).contentResolver,
            DocumentsContract.buildRootsUri(authority(requireNotNull(context))),
        )
        for (providerAccount in backend.listAccounts()) {
            val account = providerAccount.account
            cursor.addRow(
                columns,
                mapOf(
                    DocumentsContract.Root.COLUMN_ROOT_ID to accountDocumentId(account.id),
                    DocumentsContract.Root.COLUMN_DOCUMENT_ID to accountDocumentId(account.id),
                    DocumentsContract.Root.COLUMN_TITLE to rootTitle(account),
                    DocumentsContract.Root.COLUMN_SUMMARY to rootSummary(account, providerAccount.authenticationRequired),
                    DocumentsContract.Root.COLUMN_FLAGS to ROOT_FLAGS,
                    DocumentsContract.Root.COLUMN_MIME_TYPES to "*/*",
                    DocumentsContract.Root.COLUMN_AVAILABLE_BYTES to backend.filesDir.usableSpace,
                ),
            )
        }
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val columns = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(columns)
        val accountRoot = resolveAccountRoot(documentId)
        if (accountRoot != null) {
            cursor.addDocumentRow(
                columns = columns,
                documentId = documentId,
                displayName = rootTitle(accountRoot.account),
                file = null,
                directory = true,
                mutableDocument = false,
                supportsCreate = false,
            )
            return cursor
        }

        val resolved = resolveDocument(documentId)
        val type = trackedType(resolved.file)
        if (resolved.pinRoot && resolved.pin.kind == PinKind.DIR) {
            cursor.addDocumentRow(
                columns = columns,
                documentId = documentId,
                displayName = resolved.displayName,
                file = resolved.file,
                directory = true,
                mutableDocument = false,
                supportsCreate = true,
            )
            return cursor
        }
        if (type == null) throw FileNotFoundException("document does not exist")
        cursor.addDocumentRow(
            columns = columns,
            documentId = documentId,
            displayName = resolved.displayName,
            file = resolved.file,
            directory = type == TrackedType.DIRECTORY,
            mutableDocument = !resolved.pinRoot,
            supportsCreate = type == TrackedType.DIRECTORY,
        )
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(columns)
        cursor.setNotificationUri(
            requireNotNull(context).contentResolver,
            DocumentsContract.buildChildDocumentsUri(authority(requireNotNull(context)), parentDocumentId),
        )

        val accountRoot = resolveAccountRoot(parentDocumentId)
        if (accountRoot != null) {
            val pins = backend.listPins(accountRoot.account.id)
                .mapNotNull { pin -> pinRootRow(pin)?.let { row -> pin to row } }
                .sortedBy { (_, row) -> row.displayName.lowercase(Locale.ROOT) }
            for ((pin, row) in pins) {
                cursor.addDocumentRow(
                    columns = columns,
                    documentId = row.documentId,
                    displayName = row.displayName,
                    file = row.file,
                    directory = pin.kind == PinKind.DIR,
                    mutableDocument = false,
                    supportsCreate = pin.kind == PinKind.DIR,
                )
            }
            return cursor
        }

        val parent = resolveDocument(parentDocumentId)
        if (parent.pin.kind == PinKind.FILE || !parent.directory) {
            throw FileNotFoundException("document is not a directory")
        }
        if (!parent.file.isDirectory) return cursor

        val baseline = backend.loadBaseline(parent.pin.accountId, parent.pin.id).associateBy { it.rel }
        val children = parent.file.listFiles()
            ?.filter { trackedType(it) != null && !it.name.startsWith(PARTIAL_PREFIX) && !it.name.contains("..") }
            ?.sortedWith(compareBy<File> { it.name.lowercase(Locale.ROOT) }.thenBy { it.name })
            .orEmpty()
        for (child in children) {
            val type = trackedType(child) ?: continue
            val rel = childRel(parent.rel, child.name)
            if (!isListable(child, rel, type, baseline)) continue
            cursor.addDocumentRow(
                columns = columns,
                documentId = documentId(parent.pin.accountId, parent.pin.id, rel),
                displayName = child.name,
                file = child,
                directory = type == TrackedType.DIRECTORY,
                mutableDocument = true,
                supportsCreate = type == TrackedType.DIRECTORY,
            )
        }
        return cursor
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode !in setOf("r", "w", "wt", "rw")) {
            throw FileNotFoundException("unsupported mode $mode")
        }
        val resolved = resolveDocument(documentId)
        if (trackedType(resolved.file) != TrackedType.FILE) {
            throw FileNotFoundException("document is not a file")
        }
        val parcelMode = try {
            ParcelFileDescriptor.parseMode(mode)
        } catch (error: IllegalArgumentException) {
            throw FileNotFoundException("unsupported mode $mode")
        }
        if (mode == "r") {
            return ParcelFileDescriptor.open(resolved.file, parcelMode)
        }
        return try {
            ParcelFileDescriptor.open(
                resolved.file,
                parcelMode,
                Handler(Looper.getMainLooper()),
            ) {
                backend.scheduleSyncAfterEdit(resolved.pin.accountId, resolved.pin.id)
            }
        } catch (error: IOException) {
            throw FileNotFoundException(error.message ?: "cannot open document").apply { initCause(error) }
        }
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = resolveMutableParent(parentDocumentId)
        validateDisplayName(displayName)
        if (!parent.file.isDirectory) throw FileNotFoundException("parent directory does not exist")
        val target = File(parent.file, displayName)
        if (existsNoFollow(target)) throw FileNotFoundException("document already exists")
        try {
            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                Files.createDirectory(target.toPath())
            } else {
                Files.createFile(target.toPath())
            }
        } catch (error: IOException) {
            throw FileNotFoundException(error.message ?: "cannot create document").apply { initCause(error) }
        }
        backend.scheduleSyncAfterEdit(parent.pin.accountId, parent.pin.id)
        return documentId(parent.pin.accountId, parent.pin.id, childRel(parent.rel, displayName))
    }

    override fun deleteDocument(documentId: String) {
        val resolved = resolveMutableDocument(documentId)
        if (!existsNoFollow(resolved.file)) throw FileNotFoundException("document does not exist")
        val deleted = if (trackedType(resolved.file) == TrackedType.DIRECTORY) {
            resolved.file.deleteRecursively()
        } else {
            resolved.file.delete()
        }
        if (!deleted && existsNoFollow(resolved.file)) {
            throw FileNotFoundException("cannot delete document")
        }
        backend.scheduleSyncAfterEdit(resolved.pin.accountId, resolved.pin.id)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val resolved = resolveMutableDocument(documentId)
        validateDisplayName(displayName)
        if (!existsNoFollow(resolved.file)) throw FileNotFoundException("document does not exist")
        val parentFile = resolved.file.parentFile ?: throw FileNotFoundException("document has no parent")
        val target = File(parentFile, displayName)
        if (existsNoFollow(target)) throw FileNotFoundException("document already exists")
        try {
            Files.move(resolved.file.toPath(), target.toPath())
        } catch (error: IOException) {
            throw FileNotFoundException(error.message ?: "cannot rename document").apply { initCause(error) }
        }
        backend.scheduleSyncAfterEdit(resolved.pin.accountId, resolved.pin.id)
        val parentRel = resolved.rel.substringBeforeLast('/', "")
        return documentId(resolved.pin.accountId, resolved.pin.id, childRel(parentRel, displayName))
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        if (parentDocumentId == documentId) return false
        val accountRoot = resolveAccountRoot(parentDocumentId)
        if (accountRoot != null) {
            val child = runCatching { resolveDocument(documentId) }.getOrNull() ?: return false
            return child.pinRoot && child.pin.accountId == accountRoot.account.id
        }
        val parent = runCatching { resolveDocument(parentDocumentId) }.getOrNull() ?: return false
        val child = runCatching { resolveDocument(documentId) }.getOrNull() ?: return false
        if (parent.pin.accountId != child.pin.accountId || parent.pin.id != child.pin.id || parent.pin.kind == PinKind.FILE || child.pinRoot) return false
        if (!parent.directory) return false
        return parent.rel.isEmpty() || child.rel.startsWith(parent.rel + "/")
    }

    private fun resolveMutableParent(documentId: String): ResolvedDocument {
        if (resolveAccountRoot(documentId) != null) throw FileNotFoundException("cannot create at the account root")
        val parent = resolveDocument(documentId)
        if (parent.pin.kind == PinKind.FILE || !parent.directory) {
            throw FileNotFoundException("parent is not a directory")
        }
        return parent
    }

    private fun resolveMutableDocument(documentId: String): ResolvedDocument {
        val resolved = resolveDocument(documentId)
        if (resolved.pinRoot) throw FileNotFoundException("pin roots cannot be mutated")
        return resolved
    }

    private fun resolveAccountRoot(documentId: String): DocumentsProviderAccount? {
        val accounts = backend.listAccounts()
        val accountId = parseAccountDocumentId(documentId) ?: run {
            if (documentId != LEGACY_ROOT_DOCUMENT_ID) return null
            accounts.map { it.account }.singleOrNull()
                ?.takeIf { it.id == LEGACY_ACCOUNT_ID }
                ?.id
                ?: return null
        }
        return accounts.firstOrNull { it.account.id == accountId }
    }

    private fun parseAccountDocumentId(documentId: String): AccountId? {
        if (!documentId.startsWith(ACCOUNT_DOCUMENT_PREFIX)) return null
        return runCatching { AccountId(documentId.removePrefix(ACCOUNT_DOCUMENT_PREFIX)) }.getOrNull()
    }

    private fun resolveDocument(id: String): ResolvedDocument {
        val parsed = parseDocumentId(id)
        val accounts = backend.listAccounts()
        val pin = if (parsed.accountId != null) {
            if (accounts.none { it.account.id == parsed.accountId }) {
                throw FileNotFoundException("account does not exist")
            }
            backend.getPin(parsed.accountId, parsed.pinId)
        } else {
            val matches = backend.findPinsByIdAnyAccount(parsed.pinId)
            val owners = matches.map { it.accountId }.distinct()
            if (owners.size != 1) throw FileNotFoundException("legacy pin id is ambiguous")
            val candidate = matches.first()
            if (accounts.none { it.account.id == candidate.accountId }) {
                throw FileNotFoundException("account does not exist")
            }
            candidate
        } ?: throw FileNotFoundException("pin does not exist")
        val pinPath = try {
            RemotePath.parse(pin.remotePath)
        } catch (error: IllegalArgumentException) {
            throw FileNotFoundException("pin path is invalid")
        }
        val root = try {
            SyncRunner.localRoot(backend.filesDir, pin.accountId, pinPath, pin.kind == PinKind.FILE)
        } catch (error: IllegalArgumentException) {
            throw FileNotFoundException("pin root is invalid")
        }
        when (pin.kind) {
            PinKind.FILE -> if (parsed.rel != pinPath.name) throw FileNotFoundException("document does not exist")
            PinKind.DIR -> Unit
        }
        val file = if (parsed.rel.isEmpty()) root else File(root, parsed.rel)
        if (!isInside(root, file)) throw FileNotFoundException("document path is invalid")
        return ResolvedDocument(
            pin = pin,
            rel = parsed.rel,
            root = root,
            file = file,
            pinRoot = if (pin.kind == PinKind.FILE) true else parsed.rel.isEmpty(),
            displayName = if (pin.kind == PinKind.FILE) {
                pinPath.name
            } else if (parsed.rel.isEmpty()) {
                pinDisplayName(pin, pinPath)
            } else {
                file.name
            },
            directory = pin.kind == PinKind.DIR && (parsed.rel.isEmpty() || Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)),
        )
    }

    private fun pinRootRow(pin: PinRow): PinRootRow? {
        val pinPath = runCatching { RemotePath.parse(pin.remotePath) }.getOrNull() ?: return null
        val root = runCatching {
            SyncRunner.localRoot(backend.filesDir, pin.accountId, pinPath, pin.kind == PinKind.FILE)
        }.getOrNull() ?: return null
        val rel = if (pin.kind == PinKind.FILE) pinPath.name else ""
        val file = if (rel.isEmpty()) root else File(root, rel)
        val type = trackedType(file)
        if (pin.kind == PinKind.FILE) {
            if (type != TrackedType.FILE) return null
            val baseline = backend.loadBaseline(pin.accountId, pin.id).associateBy { it.rel }
            if (!isListable(file, rel, type, baseline)) return null
        }
        return PinRootRow(
            documentId = documentId(pin.accountId, pin.id, rel),
            displayName = pinDisplayName(pin, pinPath),
            file = file,
        )
    }

    private fun pinDisplayName(pin: PinRow, pinPath: RemotePath): String =
        pinPath.name.ifEmpty { pinPath.storage }.ifEmpty { pin.remotePath }

    private fun rootTitle(account: ServerAccount): String {
        val label = account.displayName?.trim()?.takeUnless { it.isEmpty() }
            ?: host(account.serverUrl)
            ?: account.serverUrl
        return "filex – $label"
    }

    private fun rootSummary(account: ServerAccount, authenticationRequired: Boolean): String {
        val user = account.email.ifBlank { account.username }.ifBlank { account.userId.toString() }
        val base = "${account.serverUrl} · $user"
        if (!authenticationRequired) return base
        return base + " · " + requireNotNull(context).getString(R.string.documents_root_authentication_required)
    }

    private fun host(serverUrl: String): String? = runCatching {
        Uri.parse(serverUrl).host?.takeUnless { it.isBlank() }
    }.getOrNull()

    private fun isListable(
        file: File,
        rel: String,
        type: TrackedType,
        baseline: Map<String, io.github.mgarmash.filex.data.db.BaselineRow>,
    ): Boolean {
        val row = baseline[rel] ?: return true
        if (row.isDir != (type == TrackedType.DIRECTORY)) return false
        return row.localSig.isNotEmpty() && localSignature(file, type) == row.localSig
    }

    private fun localSignature(file: File, type: TrackedType): String =
        if (type == TrackedType.DIRECTORY) "dir" else "${file.length()}:${file.lastModified()}"

    private fun validateDisplayName(displayName: String) {
        val invalid = displayName.isBlank() ||
            displayName == "." ||
            displayName == ".." ||
            displayName.contains("..") ||
            displayName.contains('/') ||
            displayName.contains('\u0000') ||
            displayName.startsWith(PARTIAL_PREFIX) ||
            displayName.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES
        if (invalid) throw FileNotFoundException("invalid display name")
    }

    private fun parseDocumentId(id: String): ParsedDocumentId {
        val canonicalParts = id.split(':', limit = 4)
        if (canonicalParts.size == 4 && canonicalParts[0] == "pin") {
            val canonicalAccountId = runCatching { AccountId(canonicalParts[1]) }.getOrNull()
            if (canonicalAccountId != null) {
                val pinId = canonicalParts[2].toLongOrNull()?.takeIf { it > 0 }
                    ?: throw FileNotFoundException("invalid document id")
                validateRelativePath(canonicalParts[3])
                return ParsedDocumentId(canonicalAccountId, pinId, canonicalParts[3])
            }
        }

        val legacyParts = id.split(':', limit = 3)
        if (legacyParts.size == 3 && legacyParts[0] == "pin") {
            val pinId = legacyParts[1].toLongOrNull()?.takeIf { it > 0 }
                ?: throw FileNotFoundException("invalid document id")
            validateRelativePath(legacyParts[2])
            return ParsedDocumentId(accountId = null, pinId = pinId, rel = legacyParts[2])
        }
        throw FileNotFoundException("invalid document id")
    }

    private fun validateRelativePath(rel: String) {
        val invalidRel = rel.contains("..") ||
            rel.startsWith('/') ||
            rel.contains('\u0000') ||
            (rel.isNotEmpty() && rel.split('/').any { it.isEmpty() || it == "." })
        if (invalidRel) throw FileNotFoundException("invalid document id")
    }

    private fun isInside(root: File, file: File): Boolean {
        val rootPath = root.canonicalFile.path
        val filePath = file.canonicalFile.path
        return filePath == rootPath || filePath.startsWith(rootPath + File.separator)
    }

    private fun existsNoFollow(file: File): Boolean =
        Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private fun trackedType(file: File): TrackedType? {
        val path = file.toPath()
        return when {
            Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) -> TrackedType.FILE
            Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) -> TrackedType.DIRECTORY
            else -> null
        }
    }

    private fun childRel(parentRel: String, name: String): String =
        if (parentRel.isEmpty()) name else "$parentRel/$name"

    private fun mimeType(displayName: String, directory: Boolean): String {
        if (directory) return DocumentsContract.Document.MIME_TYPE_DIR
        return OpenFileMimeTypes.resolve(null, displayName).value
    }

    private fun MatrixCursor.addDocumentRow(
        columns: Array<out String>,
        documentId: String,
        displayName: String,
        file: File?,
        directory: Boolean,
        mutableDocument: Boolean,
        supportsCreate: Boolean,
    ) {
        var flags = 0
        if (directory && supportsCreate) {
            flags = flags or DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE
        } else if (file != null && trackedType(file) == TrackedType.FILE) {
            flags = flags or DocumentsContract.Document.FLAG_SUPPORTS_WRITE
        }
        if (mutableDocument) {
            flags = flags or DocumentsContract.Document.FLAG_SUPPORTS_DELETE or
                DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        }
        addRow(
            columns,
            mapOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID to documentId,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME to displayName,
                DocumentsContract.Document.COLUMN_MIME_TYPE to mimeType(displayName, directory),
                DocumentsContract.Document.COLUMN_FLAGS to flags,
                DocumentsContract.Document.COLUMN_SIZE to if (!directory && file != null) file.length() else 0L,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED to file?.takeIf { it.exists() }?.lastModified(),
            ),
        )
    }

    private fun MatrixCursor.addRow(columns: Array<out String>, values: Map<String, Any?>) {
        val row = newRow()
        for (column in columns) {
            row.add(values[column])
        }
    }

    private data class ParsedDocumentId(val accountId: AccountId?, val pinId: Long, val rel: String)

    private data class ResolvedDocument(
        val pin: PinRow,
        val rel: String,
        val root: File,
        val file: File,
        val pinRoot: Boolean,
        val displayName: String,
        val directory: Boolean,
    )

    private data class PinRootRow(
        val documentId: String,
        val displayName: String,
        val file: File,
    )

    private enum class TrackedType { FILE, DIRECTORY }

    companion object {
        internal const val LEGACY_ROOT_DOCUMENT_ID = "pins"
        private const val ACCOUNT_DOCUMENT_PREFIX = "account:"
        private const val PARTIAL_PREFIX = ".filex-part-"
        private const val MAX_NAME_BYTES = 255
        private const val ROOT_FLAGS = DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
            DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_SUMMARY,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_MIME_TYPES,
            DocumentsContract.Root.COLUMN_AVAILABLE_BYTES,
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        internal fun accountDocumentId(accountId: AccountId): String = "account:${accountId.value}"

        internal fun documentId(accountId: AccountId, pinId: Long, rel: String): String =
            "pin:${accountId.value}:$pinId:$rel"

        internal fun authority(context: android.content.Context): String = "${context.packageName}.documents"

        internal fun notifySyncFinished(context: android.content.Context, pin: PinRow) {
            val parentDocumentId = if (pin.kind == PinKind.DIR) {
                documentId(pin.accountId, pin.id, "")
            } else {
                accountDocumentId(pin.accountId)
            }
            val uri = DocumentsContract.buildChildDocumentsUri(authority(context), parentDocumentId)
            context.contentResolver.notifyChange(uri, null)
        }
    }
}
