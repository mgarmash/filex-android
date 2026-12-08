package io.github.mgarmash.filex.data.repo

import io.github.mgarmash.filex.api.upload.UploadBookmark
import io.github.mgarmash.filex.api.upload.UploadBookmarkStore
import io.github.mgarmash.filex.data.db.UploadBookmarkDao
import io.github.mgarmash.filex.data.db.UploadBookmarkRow

/** Room-backed durable store for staged upload resume bookmarks. */
class RoomUploadBookmarkStore(
    private val dao: UploadBookmarkDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : UploadBookmarkStore {
    override suspend fun find(key: String): UploadBookmark? = dao.find(key)?.toApiBookmark()

    override suspend fun save(bookmark: UploadBookmark) {
        dao.save(bookmark.toRow(clock()))
    }

    override suspend fun delete(key: String) {
        dao.delete(key)
    }
}

private fun UploadBookmarkRow.toApiBookmark(): UploadBookmark = UploadBookmark(
    key = key,
    id = uploadId,
    remote = remote,
    localPath = localPath,
    size = size,
    mtime = mtime,
    chunkSize = chunkSize,
    offset = offset,
    hash = hash,
)

private fun UploadBookmark.toRow(createdAt: Long): UploadBookmarkRow = UploadBookmarkRow(
    key = key,
    uploadId = id,
    remote = remote,
    localPath = localPath,
    size = size,
    mtime = mtime,
    chunkSize = chunkSize,
    offset = offset,
    hash = hash,
    createdAt = createdAt,
)
