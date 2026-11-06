package com.f3tch.sources.cloud

import com.f3tch.core.auth.GoogleAuthManager
import com.f3tch.core.auth.GoogleScopes
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.core.network.NotAuthorizedException
import com.f3tch.core.network.RateLimitedException
import com.f3tch.sources.SearchSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Google Drive file metadata.
 *
 * ### Delta syncing via `changes.list`
 *
 * This is the whole reason Drive is affordable to index. Drive hands out a
 * `startPageToken`; every later sync asks only for what changed since, and
 * gets back a bounded list that includes **removals** — which neither
 * MediaStore nor the contacts provider do. So after the first pass, keeping a
 * Drive of any size current costs one or two requests.
 *
 * A stale token is rejected with 404/410 rather than silently returning
 * everything, which [CursorExpiredException] turns into
 * [SyncOutcome.CURSOR_EXPIRED] so the orchestrator clears the cursor and the
 * next pass rebuilds. Retrying a dead token forever is the standard failure
 * mode here.
 *
 * ### Metadata only
 *
 * Requests `drive.metadata.readonly`. f3tch never downloads file content: the
 * index holds names, types, times and owners, and opening a result hands off
 * to Drive, which already has the user's session. That keeps the scope
 * minimal, the sync cheap, and f3tch out of the business of storing anyone's
 * documents.
 */
@Singleton
class DriveSource @Inject constructor(
    private val api: GoogleApi,
    private val authManager: GoogleAuthManager,
    private val time: TimeSource,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SearchSource {

    override val id: SourceId = SourceId.GOOGLE_DRIVE

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val credentials = authManager.credentials.first()
            ?: return@withContext SyncReport.skipped(id, "No Google account connected")
        if (!credentials.hasScope(GoogleScopes.DRIVE_METADATA)) {
            return@withContext SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.AUTH_REQUIRED,
                message = "Reconnect to grant Drive access",
            )
        }

        val started = time.elapsedNanos()
        try {
            if (cursor == null || scope == SyncScope.FULL) {
                fullSync(writer, started)
            } else {
                deltaSync(cursor, writer, started)
            }
        } catch (e: CursorExpiredException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.CURSOR_EXPIRED,
                message = "Drive change token expired; will rebuild",
            )
        } catch (e: RateLimitedException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.RATE_LIMITED,
                message = e.message,
                retryAfterMillis = e.retryAfterMillis,
            )
        } catch (e: NotAuthorizedException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.AUTH_REQUIRED,
                message = "Google account needs reconnecting",
            )
        } catch (e: Exception) {
            F3tchLog.w(TAG, "drive sync failed", e)
            SyncReport.failed(id, scope, e.message ?: "Drive sync failed")
        }
    }

    /**
     * Enumerates files once, newest first, then takes a change token.
     *
     * The token is fetched **before** the enumeration, not after: anything
     * that changes during the walk is then picked up by the next delta rather
     * than falling into the gap between the walk finishing and the token being
     * issued.
     */
    private suspend fun fullSync(writer: IndexWriter, startedNanos: Long): SyncReport {
        val startToken = api.get<DriveStartPageToken>(
            GoogleApi.DRIVE_BASE.newBuilder()
                .addPathSegment("changes")
                .addPathSegment("startPageToken")
                .addQueryParameter("supportsAllDrives", "true")
                .build(),
        )?.startPageToken

        writer.clearSource(id)

        var pageToken: String? = null
        var written = 0
        var pages = 0

        do {
            val url = GoogleApi.DRIVE_BASE.newBuilder()
                .addPathSegment("files")
                .addQueryParameter("pageSize", PAGE_SIZE.toString())
                .addQueryParameter("orderBy", "modifiedTime desc")
                // Drive's own trash is not search results.
                .addQueryParameter("q", "trashed = false")
                .addQueryParameter("fields", FILE_FIELDS)
                .addQueryParameter("supportsAllDrives", "true")
                .addQueryParameter("includeItemsFromAllDrives", "true")
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()

            val response = api.get<DriveFileListResponse>(url) ?: break
            val documents = response.files.mapNotNull { it.toDocument() }
            if (documents.isNotEmpty()) written += writer.write(id, documents)
            pageToken = response.nextPageToken
            pages++
        } while (pageToken != null && pages < MAX_PAGES && written < MAX_DOCUMENTS)

        return SyncReport(
            sourceId = id,
            scope = SyncScope.FULL,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - startedNanos) / 1_000_000L,
            cursor = startToken,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    private suspend fun deltaSync(
        cursor: String,
        writer: IndexWriter,
        startedNanos: Long,
    ): SyncReport {
        var pageToken: String? = cursor
        var nextCursor = cursor
        var written = 0
        var removed = 0
        var pages = 0

        while (pageToken != null && pages < MAX_PAGES) {
            val url = GoogleApi.DRIVE_BASE.newBuilder()
                .addPathSegment("changes")
                .addQueryParameter("pageToken", pageToken)
                .addQueryParameter("pageSize", PAGE_SIZE.toString())
                .addQueryParameter("fields", CHANGE_FIELDS)
                .addQueryParameter("supportsAllDrives", "true")
                .addQueryParameter("includeItemsFromAllDrives", "true")
                // Removals are the whole point of using changes.list.
                .addQueryParameter("includeRemoved", "true")
                .build()

            val response = api.get<DriveChangeListResponse>(url) ?: break

            val toWrite = ArrayList<IndexDocument>()
            val toRemove = ArrayList<String>()
            for (change in response.changes) {
                val fileId = change.fileId ?: change.file?.id ?: continue
                val file = change.file
                // A file moved to trash is a removal as far as search goes,
                // even though Drive reports it as a change rather than a
                // removal.
                if (change.removed || file == null || file.trashed) {
                    toRemove += fileId
                } else {
                    file.toDocument()?.let(toWrite::add)
                }
            }

            if (toWrite.isNotEmpty()) written += writer.write(id, toWrite)
            if (toRemove.isNotEmpty()) removed += writer.remove(id, toRemove)

            response.newStartPageToken?.let { nextCursor = it }
            pageToken = response.nextPageToken
            if (pageToken == null) {
                nextCursor = response.newStartPageToken ?: nextCursor
            }
            pages++
        }

        return SyncReport(
            sourceId = id,
            scope = SyncScope.DELTA,
            documentsWritten = written,
            documentsRemoved = removed,
            durationMillis = (time.elapsedNanos() - startedNanos) / 1_000_000L,
            cursor = nextCursor,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    private companion object {
        const val TAG = "DriveSource"

        /** Drive's maximum is 1000; 200 keeps each response small on mobile. */
        const val PAGE_SIZE = 200

        /** Bounds a single sync pass so it fits a WorkManager time budget. */
        const val MAX_PAGES = 25
        const val MAX_DOCUMENTS = 5_000

        /**
         * Partial-response masks. Anything not listed is not transferred, which
         * is both a bandwidth measure and a way of not receiving data f3tch
         * has no use for.
         */
        const val FILE_FIELDS =
            "nextPageToken,files(id,name,mimeType,modifiedTime,size,webViewLink,iconLink," +
                "trashed,shared,owners(displayName,emailAddress))"

        const val CHANGE_FIELDS =
            "nextPageToken,newStartPageToken,changes(fileId,removed," +
                "file(id,name,mimeType,modifiedTime,size,webViewLink,iconLink,trashed,shared," +
                "owners(displayName,emailAddress)))"
    }
}

private fun DriveFile.toDocument(): IndexDocument? {
    val fileName = name?.takeIf { it.isNotBlank() } ?: return null
    if (trashed) return null

    val isFolder = mimeType == FOLDER_MIME
    val owner = owners.firstOrNull()?.displayName
    val modified = modifiedTime?.toEpochMillisOrZero() ?: 0L

    return IndexDocument(
        id = id,
        sourceId = SourceId.GOOGLE_DRIVE,
        category = ResultCategory.CLOUD,
        title = fileName,
        subtitle = buildString {
            append(if (isFolder) "Drive folder" else "Drive")
            if (shared) append(" · shared")
            if (owner != null) append(" · ").append(owner)
        },
        keywords = TextNormalizer.indexTerms(
            fileName.substringBeforeLast('.', fileName),
            listOfNotNull(
                fileName.substringAfterLast('.', "").takeIf { it.isNotEmpty() },
                owner,
                "drive",
            ),
        ),
        mimeType = mimeType,
        timestamp = modified,
        sizeBytes = size?.toLongOrNull() ?: 0L,
        // File names and owners, not contents.
        sensitivity = Sensitivity.PERSONAL,
        launch = LaunchAction.OpenUrl(
            webViewLink ?: "https://drive.google.com/open?id=$id",
        ),
        icon = IconRef.Builtin(driveIconFor(mimeType, isFolder)),
    )
}

private const val FOLDER_MIME = "application/vnd.google-apps.folder"

private fun driveIconFor(mimeType: String?, isFolder: Boolean): String = when {
    isFolder -> "folder"
    mimeType == null -> "cloud"
    mimeType.contains("spreadsheet") -> "file_sheet"
    mimeType.contains("presentation") -> "file_doc"
    mimeType.contains("document") -> "file_doc"
    mimeType == "application/pdf" -> "file_pdf"
    mimeType.startsWith("image/") -> "file_image"
    mimeType.startsWith("video/") -> "file_video"
    mimeType.startsWith("audio/") -> "file_audio"
    else -> "cloud"
}

/** Drive returns RFC 3339; a malformed value must not fail a whole page. */
private fun String.toEpochMillisOrZero(): Long =
    try {
        Instant.parse(this).toEpochMilli()
    } catch (_: DateTimeParseException) {
        0L
    }
