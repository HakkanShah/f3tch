package com.f3tch.core.model

/** How much work a sync pass should do. */
enum class SyncScope {
    /**
     * Rebuild from scratch: drop the source's namespace and re-enumerate.
     * Used on first connect, after a permission is newly granted, and when a
     * delta cursor is rejected by the server as too old.
     */
    FULL,

    /** Apply changes since the stored cursor. The steady state. */
    DELTA,
}

/** Outcome of one sync pass; persisted for the privacy dashboard and backoff. */
data class SyncReport(
    val sourceId: SourceId,
    val scope: SyncScope,
    val documentsWritten: Int = 0,
    val documentsRemoved: Int = 0,
    val durationMillis: Long = 0L,
    /** Next cursor to persist (page token, historyId, generation, timestamp). */
    val cursor: String? = null,
    val outcome: SyncOutcome = SyncOutcome.SUCCESS,
    val message: String? = null,
    /** Server-advised delay before retrying, from `Retry-After` or similar. */
    val retryAfterMillis: Long? = null,
) {
    companion object {
        fun skipped(sourceId: SourceId, reason: String): SyncReport = SyncReport(
            sourceId = sourceId,
            scope = SyncScope.DELTA,
            outcome = SyncOutcome.SKIPPED,
            message = reason,
        )

        fun failed(sourceId: SourceId, scope: SyncScope, reason: String, retryAfterMillis: Long? = null) =
            SyncReport(
                sourceId = sourceId,
                scope = scope,
                outcome = SyncOutcome.FAILED,
                message = reason,
                retryAfterMillis = retryAfterMillis,
            )
    }
}

enum class SyncOutcome {
    SUCCESS,

    /** Nothing to do: disabled, permission missing, no network, quota spent. */
    SKIPPED,

    /** Transient failure; retry with backoff. */
    FAILED,

    /** The cursor was rejected; the next pass must be [SyncScope.FULL]. */
    CURSOR_EXPIRED,

    /** Rate limited or out of daily quota; retry after [SyncReport.retryAfterMillis]. */
    RATE_LIMITED,

    /** Credentials are gone; the user has to reconnect. */
    AUTH_REQUIRED,
}

/** Live, user-visible state of one source, surfaced in the privacy dashboard. */
data class SourceStatus(
    val sourceId: SourceId,
    val enabled: Boolean,
    val permissionGranted: Boolean,
    val authorized: Boolean,
    val documentCount: Int,
    val lastSyncAtMillis: Long,
    val lastOutcome: SyncOutcome?,
    val lastMessage: String?,
) {
    val needsAttention: Boolean
        get() = enabled && (!permissionGranted || !authorized ||
            lastOutcome == SyncOutcome.AUTH_REQUIRED || lastOutcome == SyncOutcome.FAILED)
}
