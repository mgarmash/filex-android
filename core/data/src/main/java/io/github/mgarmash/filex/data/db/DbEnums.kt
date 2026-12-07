package io.github.mgarmash.filex.data.db

enum class RemoteEntryType { FILE, DIR }

enum class PinKind { FILE, DIR }

enum class PinStatus {
    IDLE,
    QUEUED,
    SYNCING,
    ERROR,
    REMOTE_MISSING,
    LOCAL_MISSING,
    HOLDING,
    AUTH_REQUIRED,
}

enum class SyncIssueKind { CONFLICT_COPY, MIXED, NAME_TOO_LONG, FAILED }

enum class TransferDirection { UP, DOWN }

enum class TransferState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

enum class TransferPurpose { USER, OPEN, SAVE_AS }

enum class ShareCacheState { ACTIVE, EXPIRED, EXHAUSTED, REVOKED, UNKNOWN }

enum class LogLevel { VERBOSE, DEBUG, INFO, WARN, ERROR }
