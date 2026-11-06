package com.f3tch.core.index

import android.content.Context
import androidx.appsearch.app.AppSearchSession
import androidx.appsearch.app.Features
import androidx.appsearch.app.PutDocumentsRequest
import androidx.appsearch.app.RemoveByDocumentIdRequest
import androidx.appsearch.app.ReportUsageRequest
import androidx.appsearch.app.SearchSpec
import androidx.appsearch.app.SetSchemaRequest
import androidx.appsearch.localstorage.LocalStorage
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.index.schema.F3tchSchema
import com.f3tch.core.index.util.await
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.index.di.IndexDispatcher
import com.f3tch.core.model.SourceId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the single [AppSearchSession] f3tch uses, and is the only thing in the
 * codebase allowed to talk to AppSearch directly.
 *
 * ### Session lifetime
 *
 * Opening a session is not free, and the overlay's latency budget cannot
 * absorb it on the first keystroke. So the session is created once, lazily but
 * idempotently (guarded by a [Mutex] so concurrent first-callers cannot race
 * into two sessions), and then kept for the process lifetime. [warmUp] exists
 * so the overlay service can pay that cost at service start instead.
 *
 * ### Durability
 *
 * `requestFlushAsync()` is deliberately *not* called per write. AppSearch
 * persists lazily by design, and flushing on every batch would turn an
 * incremental sync into a storm of fsyncs — directly against the battery goal.
 * Flushing happens at natural boundaries: end of a sync pass, and from the
 * maintenance worker. Losing a few seconds of index on a hard kill is
 * acceptable because every document is re-derivable from its source.
 */
@Singleton
class AppSearchIndex @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mapper: DocumentMapper,
    @IndexDispatcher private val ioDispatcher: CoroutineDispatcher,
) : IndexWriter {

    private val sessionMutex = Mutex()

    @Volatile
    private var session: AppSearchSession? = null

    @Volatile
    private var featuresSnapshot: IndexFeatures = IndexFeatures()

    /** Capabilities of the backing AppSearch implementation. */
    val features: IndexFeatures get() = featuresSnapshot

    /**
     * Opens the session and applies the schema. Safe to call repeatedly and
     * from anywhere; only the first call does work.
     */
    suspend fun warmUp() {
        session()
    }

    private suspend fun session(): AppSearchSession {
        session?.let { return it }
        return sessionMutex.withLock {
            session?.let { return@withLock it }
            withContext(ioDispatcher) {
                // No `setPersistToDiskRecoveryProof` here: it is
                // @RestrictTo(LIBRARY_GROUP) in AppSearch, so calling it from
                // outside androidx is relying on an API that can change or
                // vanish without notice. The default durability behaviour is
                // adequate because every document is re-derivable from its
                // source — an unclean shutdown costs a re-index, not data.
                val ctx = LocalStorage.SearchContext.Builder(context, F3TCH_DATABASE_NAME)
                    .build()
                val opened = LocalStorage.createSearchSessionAsync(ctx).await()
                featuresSnapshot = IndexFeatures.from(opened.features)
                F3tchSchema.rfc822Supported = featuresSnapshot.rfc822Tokenizer
                applySchema(opened)
                session = opened
                opened
            }
        }
    }

    private suspend fun applySchema(session: AppSearchSession) {
        val request = SetSchemaRequest.Builder()
            .addSchemas(F3tchSchema.schema)
            .setVersion(F3tchSchema.VERSION)
            // f3tch's index is private: nothing is exposed to system search or
            // to other packages. This is the single line that keeps indexed
            // personal content from leaking off-app.
            .setSchemaTypeDisplayedBySystem(F3tchSchema.SCHEMA_TYPE, false)
            // Documents incompatible with a changed schema are dropped rather
            // than migrated: they are all re-derivable, and a Migrator would be
            // dead weight to maintain.
            .setForceOverride(true)
            .build()
        val response = session.setSchemaAsync(request).await()
        if (response.migrationFailures.isNotEmpty()) {
            F3tchLog.w(TAG, "schema migration reported ${response.migrationFailures.size} failures")
        }
    }

    // --- IndexWriter ---------------------------------------------------------

    override suspend fun write(sourceId: SourceId, documents: List<IndexDocument>): Int {
        if (documents.isEmpty()) return 0
        val session = session()
        var written = 0
        // AppSearch rejects oversized requests, and smaller batches keep peak
        // memory flat during a full re-index of a large Drive or media store.
        for (chunk in documents.chunked(PUT_BATCH_SIZE)) {
            val generic = chunk.mapNotNull { doc ->
                runCatching { mapper.toGenericDocument(doc) }
                    .onFailure { F3tchLog.w(TAG, "skipping unmappable document ${doc.id}", it) }
                    .getOrNull()
            }
            if (generic.isEmpty()) continue
            val request = PutDocumentsRequest.Builder().addGenericDocuments(generic).build()
            val result = withContext(ioDispatcher) { session.putAsync(request).await() }
            written += result.successes.size
            if (result.failures.isNotEmpty()) {
                val first = result.failures.entries.first()
                F3tchLog.w(
                    TAG,
                    "put: ${result.failures.size}/${generic.size} failed for ${sourceId.key}; " +
                        "first=${first.value.resultCode} ${first.value.errorMessage}",
                )
            }
        }
        return written
    }

    override suspend fun remove(sourceId: SourceId, ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        val session = session()
        var removed = 0
        for (chunk in ids.chunked(PUT_BATCH_SIZE)) {
            val request = RemoveByDocumentIdRequest
                .Builder(IndexNamespaces.of(sourceId))
                .addIds(chunk)
                .build()
            val result = withContext(ioDispatcher) { session.removeAsync(request).await() }
            removed += result.successes.size
        }
        return removed
    }

    override suspend fun clearSource(sourceId: SourceId) {
        val session = session()
        val spec = SearchSpec.Builder()
            .addFilterNamespaces(IndexNamespaces.of(sourceId))
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            .build()
        // An empty query with a namespace filter matches that namespace whole.
        withContext(ioDispatcher) { session.removeAsync("", spec).await() }
        F3tchLog.i(TAG, "cleared namespace ${sourceId.key}")
    }

    override suspend fun countFor(sourceId: SourceId): Int {
        val session = session()
        val spec = SearchSpec.Builder()
            .addFilterNamespaces(IndexNamespaces.of(sourceId))
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            .setResultCountPerPage(MAX_COUNT_PAGE)
            // Only ids are needed; projecting nothing avoids hydrating bodies.
            .addProjection(F3tchSchema.SCHEMA_TYPE, emptyList())
            .build()
        return withContext(ioDispatcher) {
            session.search("", spec).use { results ->
                var total = 0
                while (true) {
                    val page = results.getNextPageAsync().await()
                    if (page.isEmpty()) break
                    total += page.size
                    if (page.size < MAX_COUNT_PAGE) break
                }
                total
            }
        }
    }

    // --- Query ---------------------------------------------------------------

    /**
     * Runs a prepared [spec] against [queryExpression] and returns at most
     * [limit] documents, paired with their AppSearch ranking signal.
     *
     * Only the first page or two is ever read: a search box shows a handful of
     * rows, and draining every page would defeat the point of a bounded query.
     */
    suspend fun query(
        queryExpression: String,
        spec: SearchSpec,
        limit: Int,
    ): List<ScoredDocument> = withContext(ioDispatcher) {
        val session = session()
        session.search(queryExpression, spec).use { results ->
            val out = ArrayList<ScoredDocument>(limit)
            while (out.size < limit) {
                val page = results.getNextPageAsync().await()
                if (page.isEmpty()) break
                for (r in page) {
                    val doc = mapper.fromGenericDocument(r.genericDocument) ?: continue
                    out += ScoredDocument(
                        document = doc,
                        rankingSignal = r.rankingSignal,
                        snippet = r.firstSnippet(),
                    )
                    if (out.size >= limit) break
                }
            }
            out
        }
    }

    /**
     * Tells AppSearch a document was opened.
     *
     * This is what makes `usageCount` / `usageLastUsedTimestamp` usable as
     * ranking terms, so frequently-launched things rise without f3tch
     * maintaining its own counter in the hot path.
     */
    suspend fun reportUsage(sourceId: SourceId, documentId: String, atMillis: Long) {
        val session = session()
        val request = ReportUsageRequest
            .Builder(IndexNamespaces.of(sourceId), documentId)
            .setUsageTimestampMillis(atMillis)
            .build()
        runCatching { withContext(ioDispatcher) { session.reportUsageAsync(request).await() } }
            .onFailure { F3tchLog.w(TAG, "reportUsage failed for ${sourceId.key}", it) }
    }

    /** Forces a durability point. Called at sync boundaries, never per write. */
    override suspend fun flush() {
        val session = session ?: return
        runCatching { withContext(ioDispatcher) { session.requestFlushAsync().await() } }
            .onFailure { F3tchLog.w(TAG, "flush failed", it) }
    }

    /** On-disk footprint, for the storage line in the privacy dashboard. */
    suspend fun storageBytes(): Long {
        val session = session()
        return runCatching {
            withContext(ioDispatcher) { session.storageInfoAsync.await().sizeBytes }
        }.getOrDefault(0L)
    }

    /** Drops every f3tch document from every namespace. */
    override suspend fun clearAll() {
        SourceId.indexed.forEach { clearSource(it) }
        flush()
    }

    companion object {
        private const val TAG = "AppSearchIndex"

        /**
         * Documents per `putAsync`. 100 keeps each request comfortably under
         * AppSearch's transaction limits while still amortising IPC.
         */
        internal const val PUT_BATCH_SIZE = 100
        private const val MAX_COUNT_PAGE = 200
    }
}

/** A document plus the signals AppSearch returned for it. */
data class ScoredDocument(
    val document: IndexDocument,
    val rankingSignal: Double,
    val snippet: String?,
)

/** Which optional AppSearch capabilities the current backend supports. */
data class IndexFeatures(
    val propertyWeights: Boolean = false,
    val advancedRanking: Boolean = false,
    val numericSearch: Boolean = false,
    val listFilterQueryLanguage: Boolean = false,
    val rfc822Tokenizer: Boolean = false,
    val groupingPerSchema: Boolean = false,
) {
    companion object {
        fun from(features: Features): IndexFeatures = IndexFeatures(
            propertyWeights = features.isFeatureSupported(Features.SEARCH_SPEC_PROPERTY_WEIGHTS),
            advancedRanking = features.isFeatureSupported(Features.SEARCH_SPEC_ADVANCED_RANKING_EXPRESSION),
            numericSearch = features.isFeatureSupported(Features.NUMERIC_SEARCH),
            listFilterQueryLanguage = features.isFeatureSupported(Features.LIST_FILTER_QUERY_LANGUAGE),
            rfc822Tokenizer = features.isFeatureSupported(Features.TOKENIZER_TYPE_RFC822),
            groupingPerSchema = features.isFeatureSupported(Features.SEARCH_SPEC_GROUPING_TYPE_PER_SCHEMA),
        )
    }
}

/**
 * Best available highlight for a hit.
 *
 * `getSnippet()` is only populated when the query asked for snippets
 * (`setSnippetCount`), and `getExactMatch()` is the cheaper fallback that is
 * always present. Returns null rather than an empty string so callers can
 * distinguish "no highlight" from "empty highlight".
 */
private fun androidx.appsearch.app.SearchResult.firstSnippet(): String? {
    val info = matchInfos.firstOrNull() ?: return null
    return runCatching {
        info.snippet.toString().takeIf { it.isNotBlank() }
            ?: info.exactMatch.toString().takeIf { it.isNotBlank() }
    }.getOrNull()
}
