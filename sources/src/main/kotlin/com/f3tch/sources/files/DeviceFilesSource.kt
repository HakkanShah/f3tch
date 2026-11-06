package com.f3tch.sources.files

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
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
import com.f3tch.sources.SearchSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Files on the device, via MediaStore.
 *
 * ### Delta syncing
 *
 * MediaStore is the one provider that gives a proper change token:
 * `MediaStore.getGeneration()` (API 30+) is a monotonically increasing number
 * for the volume, and `MediaStore.MediaColumns.GENERATION_MODIFIED` on each
 * row says when that row last changed. Comparing against a stored generation
 * is exact — no clock skew, no missed writes inside a one-second
 * `DATE_MODIFIED` granularity, no re-reading rows that have not changed.
 *
 * Below API 30 there is no generation, so the source falls back to
 * `DATE_MODIFIED`, which is correct but coarse (and can miss a file modified
 * within the same second as the cursor). The fallback deliberately re-reads
 * one second of overlap rather than risk dropping a row.
 *
 * Deletions are not visible in either scheme — a deleted row simply is not
 * returned — so the periodic [SyncScope.FULL] pass exists to reconcile them.
 *
 * ### Scope
 *
 * Only user-meaningful documents and media are indexed, and only above a size
 * floor. A device has tens of thousands of thumbnails, caches and `.nomedia`
 * fragments; indexing them would bloat the index, slow every query and surface
 * nothing anyone searches for.
 */
@Singleton
class DeviceFilesSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.DEVICE_FILES

    override val requiredPermissions: List<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val started = time.elapsedNanos()
        val resolver = context.contentResolver
        val collection = filesCollection()

        val state = FileCursorState.parse(cursor)
        val effectiveScope = if (state == null) SyncScope.FULL else scope

        if (effectiveScope == SyncScope.FULL) {
            writer.clearSource(id)
        }

        val (selection, args) = buildSelection(effectiveScope, state)
        var written = 0
        var newestModified = state?.lastModifiedSeconds ?: 0L

        try {
            resolver.query(
                collection,
                PROJECTION,
                selection,
                args,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                val batch = ArrayList<IndexDocument>(BATCH)
                while (c.moveToNext()) {
                    val doc = c.toDocument(collection) ?: continue
                    newestModified = maxOf(newestModified, c.getLongOrZero(MediaStore.MediaColumns.DATE_MODIFIED))
                    batch += doc
                    if (batch.size >= BATCH) {
                        written += writer.write(id, batch)
                        batch.clear()
                    }
                    if (written >= MAX_DOCUMENTS) break
                }
                if (batch.isNotEmpty()) written += writer.write(id, batch)
            }
        } catch (e: SecurityException) {
            return@withContext SyncReport.skipped(id, "Storage permission not granted")
        } catch (e: Exception) {
            F3tchLog.w(TAG, "MediaStore query failed", e)
            return@withContext SyncReport.failed(id, effectiveScope, e.message ?: "MediaStore query failed")
        }

        val nextCursor = FileCursorState(
            generation = currentGeneration(resolver),
            lastModifiedSeconds = newestModified,
        ).serialize()

        SyncReport(
            sourceId = id,
            scope = effectiveScope,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
            cursor = nextCursor,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    /**
     * Narrows the query as far as the provider allows.
     *
     * Pushing the mime-type and size filters into the `selection` rather than
     * filtering in Kotlin matters a great deal here: the alternative is
     * marshalling every row of a 40,000-row cursor across a Binder boundary to
     * throw most of them away.
     */
    private fun buildSelection(scope: SyncScope, state: FileCursorState?): Pair<String, Array<String>> {
        val clauses = ArrayList<String>(4)
        val args = ArrayList<String>(4)

        clauses += "${MediaStore.MediaColumns.SIZE} >= ?"
        args += MIN_SIZE_BYTES.toString()

        // Indexable mime families. `IN` on a literal list rather than many ORs.
        val mimePlaceholders = INDEXED_MIME_PREFIXES.joinToString(" OR ") {
            "${MediaStore.MediaColumns.MIME_TYPE} LIKE ?"
        }
        clauses += "($mimePlaceholders)"
        INDEXED_MIME_PREFIXES.forEach { args += it }

        clauses += "${MediaStore.MediaColumns.DISPLAY_NAME} IS NOT NULL"

        if (scope == SyncScope.DELTA && state != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && state.generation > 0) {
                clauses += "${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?"
                args += state.generation.toString()
            } else if (state.lastModifiedSeconds > 0) {
                // One second of overlap: DATE_MODIFIED has second granularity,
                // so `>` on the exact value can drop a sibling write.
                clauses += "${MediaStore.MediaColumns.DATE_MODIFIED} >= ?"
                args += (state.lastModifiedSeconds - 1).coerceAtLeast(0L).toString()
            }
        }

        return clauses.joinToString(" AND ") to args.toTypedArray()
    }

    private fun filesCollection(): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Files.getContentUri("external")
        }

    private fun currentGeneration(resolver: ContentResolver): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL) }
                .getOrDefault(0L)
        } else {
            0L
        }

    internal companion object {
        private const val TAG = "DeviceFiles"

        /** Documents written per index batch. */
        private const val BATCH = 200

        /**
         * Hard ceiling on indexed files. A 40k-photo library adds nothing over
         * the most recent few thousand for search purposes, and the index has
         * to stay small enough to query in single-digit milliseconds.
         */
        private const val MAX_DOCUMENTS = 8_000

        /** Below 8KB it is a thumbnail, an icon or a cache fragment. */
        private const val MIN_SIZE_BYTES = 8 * 1024

        val INDEXED_MIME_PREFIXES = listOf(
            "image/%",
            "video/%",
            "audio/%",
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.%",
            "application/vnd.oasis.opendocument.%",
            "application/zip",
            "application/epub+zip",
            "text/%",
        )

        val PROJECTION = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
    }
}

/**
 * The opaque cursor this source round-trips through [SyncReport.cursor].
 *
 * Both values are kept because which one is usable depends on the API level,
 * and a device can be upgraded between syncs.
 */
internal data class FileCursorState(
    val generation: Long,
    val lastModifiedSeconds: Long,
) {
    fun serialize(): String = "$generation:$lastModifiedSeconds"

    companion object {
        fun parse(raw: String?): FileCursorState? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(':')
            if (parts.size != 2) return null
            val gen = parts[0].toLongOrNull() ?: return null
            val mod = parts[1].toLongOrNull() ?: return null
            return FileCursorState(gen, mod)
        }
    }
}

private fun Cursor.getLongOrZero(column: String): Long {
    val idx = getColumnIndex(column)
    return if (idx < 0 || isNull(idx)) 0L else getLong(idx)
}

private fun Cursor.getStringOrNull(column: String): String? {
    val idx = getColumnIndex(column)
    return if (idx < 0 || isNull(idx)) null else getString(idx)
}

private fun Cursor.toDocument(collection: Uri): IndexDocument? {
    val id = getLongOrZero(MediaStore.MediaColumns._ID).takeIf { it != 0L } ?: return null
    val name = getStringOrNull(MediaStore.MediaColumns.DISPLAY_NAME)?.takeIf { it.isNotBlank() }
        ?: return null
    val mime = getStringOrNull(MediaStore.MediaColumns.MIME_TYPE)
    val size = getLongOrZero(MediaStore.MediaColumns.SIZE)
    // MediaStore stores DATE_MODIFIED in seconds; the rest of f3tch is millis.
    val modifiedMillis = getLongOrZero(MediaStore.MediaColumns.DATE_MODIFIED) * 1000L
    val relativePath = getStringOrNull(MediaStore.MediaColumns.RELATIVE_PATH)?.trimEnd('/')
    val uri = Uri.withAppendedPath(collection, id.toString()).toString()

    val extension = name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() }

    return IndexDocument(
        id = id.toString(),
        sourceId = SourceId.DEVICE_FILES,
        category = ResultCategory.FILES,
        title = name,
        subtitle = relativePath,
        keywords = TextNormalizer.indexTerms(
            // Index the stem separately so "report" matches "report-final.pdf".
            name.substringBeforeLast('.', name),
            listOfNotNull(extension, relativePath?.substringAfterLast('/')),
        ),
        mimeType = mime,
        timestamp = modifiedMillis,
        sizeBytes = size,
        // File *names* are personal but not content; the body is never read.
        sensitivity = Sensitivity.PERSONAL,
        launch = LaunchAction.ViewUri(uri, mime),
        icon = if (mime?.startsWith("image/") == true || mime?.startsWith("video/") == true) {
            IconRef.Thumbnail(uri)
        } else {
            IconRef.Builtin(builtinIconFor(mime, extension))
        },
    )
}

private fun builtinIconFor(mime: String?, extension: String?): String = when {
    mime == "application/pdf" || extension == "pdf" -> "file_pdf"
    mime?.contains("spreadsheet") == true || extension in setOf("xls", "xlsx", "csv", "ods") -> "file_sheet"
    mime?.contains("word") == true || extension in setOf("doc", "docx", "odt", "rtf") -> "file_doc"
    mime?.startsWith("image/") == true -> "file_image"
    mime?.startsWith("video/") == true -> "file_video"
    mime?.startsWith("audio/") == true -> "file_audio"
    else -> "file"
}
