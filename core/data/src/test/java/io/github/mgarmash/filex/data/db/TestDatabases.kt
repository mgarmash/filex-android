package io.github.mgarmash.filex.data.db

import android.content.Context
import androidx.room.Room
import io.github.mgarmash.filex.model.EntryType

fun newTestDatabase(context: Context): FilexDatabase =
    Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
        .allowMainThreadQueries()
        .build()

fun testPin(
    remotePath: String,
    kind: PinKind = PinKind.DIR,
    createdAt: Long = 1_000L,
): PinRow = PinRow(
    remotePath = remotePath,
    kind = kind,
    createdAt = createdAt,
)

fun testRemoteEntry(
    parent: String,
    name: String,
    type: EntryType = EntryType.FILE,
    fetchedAt: Long = 1_000L,
): RemoteEntryRow {
    val path = if (parent.endsWith("/")) parent + name else "$parent/$name"
    return RemoteEntryRow(
        path = path,
        parent = parent,
        name = name,
        type = type,
        size = 10L,
        lastModified = 2_000L,
        nodeId = 0L,
        mime = null,
        thumbUrl = null,
        fetchedAt = fetchedAt,
    )
}

fun testTransfer(
    createdAt: Long,
    state: TransferState = TransferState.QUEUED,
    bytesDone: Long = 0L,
): TransferRow = TransferRow(
    direction = TransferDirection.DOWN,
    remotePath = "a://file-$createdAt.bin",
    localUri = "/tmp/file-$createdAt.bin",
    displayName = "file-$createdAt.bin",
    size = 100L,
    bytesDone = bytesDone,
    state = state,
    error = null,
    createdAt = createdAt,
    updatedAt = createdAt,
    workId = null,
    purpose = TransferPurpose.USER,
    mime = null,
    remoteSig = null,
    expect = null,
)
