package com.f3tch.sources.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.datastore.SettingsRepository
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Indexes folders the user has handed over with the system folder picker.
 *
 * ### Why this source has to exist at all
 *
 * On Android 13 and up there is no permission that lets an ordinary app read
 * *documents* from shared storage. `READ_MEDIA_IMAGES`, `_VIDEO` and `_AUDIO`
 * grant exactly what they say, and `MediaStore.Files` filters its results to
 * what the caller is allowed to see — so a PDF in Documents or a spreadsheet
 * in Downloads is simply absent from every MediaStore query, however it is
 * written. That is why file search appeared broken: photos came back and
 * nothing else ever could.
 *
 * The alternatives are `MANAGE_EXTERNAL_STORAGE`, which is restricted on Play
 * and is a sledgehammer for a search app, or asking the user to point at the
 * folders they care about. This takes the second route, which also makes the
 * scope legible: the privacy screen can list exactly which folders are read,
 * and removing one is a single tap.
 *
 * ### Scanning
 *
 * A tree walk, breadth-first, with hard caps on folders visited and documents
 * written. There is no change notification and no generation counter for a
 * SAF tree, so every pass is a full re-scan — which is affordable only
 * because the caps keep it bounded and because the user chose the folders.
 * Hidden folders are skipped, as are files below a size floor, for the same
 * reason the MediaStore source skips them: caches and thumbnail fragments are
 * not things anyone searches for.
 *
 * A granted URI is a claim, not a fact. The permission can be revoked, the
 * app's storage cleared, or the SD card removed, so each root is opened
 * defensively and a root that fails is skipped rather than failing the sync.
 */
@Singleton
class IndexedFoldersSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.INDEXED_FOLDERS

    /**
     * None. Access comes from a persisted URI grant the user made through the
     * picker, which is not a runtime permission and cannot be requested.
     */
    override val requiredPermissions: List<String> = emptyList()

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val started = time.elapsedNanos()
        val roots = settings.settings.first().indexedFolders

        // Always a full pass: see the class comment. Clearing first is also
        // how a folder the user removed stops appearing in results.
        writer.clearSource(id)

        if (roots.isEmpty()) {
            return@withContext report(started, SyncScope.FULL, 0)
        }

        var written = 0
        val batch = ArrayList<IndexDocument>(BATCH)

        for (root in roots) {
            if (written >= MAX_DOCUMENTS) break
            val treeUri = runCatching { Uri.parse(root) }.getOrNull() ?: continue
            if (!stillGranted(treeUri)) {
                F3tchLog.w(TAG, "folder grant no longer held, skipping: $root")
                continue
            }
            written += walk(treeUri, writer, batch, written)
        }

        if (batch.isNotEmpty()) written += writer.write(id, batch)
        report(started, SyncScope.FULL, written)
    }

    /**
     * Whether the persisted grant for this tree is still held.
     *
     * Checked against the list the system keeps rather than by attempting a
     * read, so a revoked folder is skipped quietly instead of throwing a
     * SecurityException into the middle of a sync.
     */
    private fun stillGranted(treeUri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any {
            it.isReadPermission && it.uri == treeUri
        }

    /** Breadth-first so a deep folder cannot starve the rest of the tree. */
    private suspend fun walk(
        treeUri: Uri,
        writer: IndexWriter,
        batch: MutableList<IndexDocument>,
        alreadyWritten: Int,
    ): Int {
        var written = 0
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return 0

        val queue = ArrayDeque<Pair<String, String>>()
        queue += rootId to ""
        var foldersVisited = 0

        while (queue.isNotEmpty()) {
            // A tree walk is the kind of loop that keeps running after the
            // caller has given up on it, so check before every folder.
            coroutineContext.ensureActive()

            if (foldersVisited >= MAX_FOLDERS) {
                F3tchLog.w(TAG, "folder cap reached, stopping walk")
                break
            }
            if (alreadyWritten + written >= MAX_DOCUMENTS) break

            val (documentId, path) = queue.removeFirst()
            foldersVisited++

            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val cursor = runCatching {
                context.contentResolver.query(children, PROJECTION, null, null, null)
            }.onFailure { F3tchLog.w(TAG, "could not list folder", it) }.getOrNull() ?: continue

            cursor.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modifiedIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idIdx < 0 || nameIdx < 0 || mimeIdx < 0) return@use

                while (c.moveToNext()) {
                    if (alreadyWritten + written >= MAX_DOCUMENTS) break

                    val childId = c.getString(idIdx) ?: continue
                    val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                    val mime = c.getString(mimeIdx)

                    if (name.startsWith('.')) continue

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        queue += childId to if (path.isEmpty()) name else "$path/$name"
                        continue
                    }

                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                    if (size in 1 until MIN_SIZE_BYTES) continue

                    val modified =
                        if (modifiedIdx >= 0 && !c.isNull(modifiedIdx)) c.getLong(modifiedIdx) else 0L

                    batch += document(
                        treeUri = treeUri,
                        documentId = childId,
                        name = name,
                        path = path,
                        mime = mime,
                        size = size,
                        modifiedMillis = modified,
                    )

                    if (batch.size >= BATCH) {
                        written += writer.write(id, batch)
                        batch.clear()
                    }
                }
            }
        }
        return written
    }

    private fun document(
        treeUri: Uri,
        documentId: String,
        name: String,
        path: String,
        mime: String?,
        size: Long,
        modifiedMillis: Long,
    ): IndexDocument {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId).toString()
        val extension = name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() }

        return IndexDocument(
            // The document id is unique within its provider, and the tree is
            // part of it, so this is stable across re-scans — which is what
            // makes a re-scan an upsert rather than a duplicate.
            id = documentId,
            sourceId = SourceId.INDEXED_FOLDERS,
            category = ResultCategory.FILES,
            title = name,
            subtitle = path.ifEmpty { null },
            keywords = TextNormalizer.indexTerms(
                // The stem separately, so "report" finds "report-final.pdf".
                name.substringBeforeLast('.', name),
                listOfNotNull(extension, path.substringAfterLast('/').takeIf { it.isNotEmpty() }),
            ),
            mimeType = mime,
            timestamp = modifiedMillis,
            sizeBytes = size,
            // File names, not contents. Nothing inside the file is read.
            sensitivity = Sensitivity.PERSONAL,
            launch = LaunchAction.ViewUri(uri, mime),
            icon = if (mime?.startsWith("image/") == true || mime?.startsWith("video/") == true) {
                IconRef.Thumbnail(uri)
            } else {
                IconRef.Builtin(folderFileIcon(mime, extension))
            },
        )
    }

    private fun report(startedNanos: Long, scope: SyncScope, written: Int) = SyncReport(
        sourceId = id,
        scope = scope,
        documentsWritten = written,
        durationMillis = (time.elapsedNanos() - startedNanos) / 1_000_000L,
        cursor = null,
        outcome = SyncOutcome.SUCCESS,
    )

    private companion object {
        const val TAG = "IndexedFolders"

        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        const val BATCH = 100

        /**
         * Bounded because a user can point this at the storage root. Past a
         * few thousand documents the index stops being a search aid and
         * starts being a second copy of the filesystem.
         */
        const val MAX_DOCUMENTS = 4_000
        const val MAX_FOLDERS = 1_500

        /** Below this it is a cache fragment, not a document. */
        const val MIN_SIZE_BYTES = 1_024L
    }
}

/**
 * Deliberately a copy of the MediaStore source's mapping rather than a shared
 * helper: the two sources see different metadata (SAF reports a MIME type the
 * provider chose, MediaStore reports one it scanned) and they are free to
 * diverge. Sharing it would make either one's change the other one's bug.
 */
private fun folderFileIcon(mime: String?, extension: String?): String = when {
    mime == "application/pdf" || extension == "pdf" -> "file_pdf"
    mime?.contains("spreadsheet") == true || extension in setOf("xls", "xlsx", "csv", "ods") -> "file_sheet"
    mime?.contains("word") == true || extension in setOf("doc", "docx", "odt", "rtf") -> "file_doc"
    mime?.startsWith("image/") == true -> "file_image"
    mime?.startsWith("video/") == true -> "file_video"
    mime?.startsWith("audio/") == true -> "file_audio"
    else -> "file"
}
