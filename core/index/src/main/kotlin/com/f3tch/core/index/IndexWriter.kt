package com.f3tch.core.index

import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.SourceId

/**
 * The write surface sources are given.
 *
 * Narrow on purpose: a source can add documents to *its own* namespace and
 * remove documents from it, and nothing else. It cannot query, cannot touch
 * another source's data, and cannot reconfigure the schema. That keeps a
 * misbehaving connector from being able to corrupt the index or leak across
 * source boundaries.
 */
interface IndexWriter {

    /**
     * Upserts [documents] belonging to [sourceId].
     *
     * Implementations batch internally; callers should stream documents in as
     * they are produced rather than accumulating the whole source in memory.
     *
     * @return the number of documents successfully written.
     */
    suspend fun write(sourceId: SourceId, documents: List<IndexDocument>): Int

    /** Removes specific documents by id from [sourceId]'s namespace. */
    suspend fun remove(sourceId: SourceId, ids: List<String>): Int

    /**
     * Drops every document belonging to [sourceId].
     *
     * Used for [com.f3tch.core.model.SyncScope.FULL] passes, when a source is
     * switched off, and when an account is disconnected.
     */
    suspend fun clearSource(sourceId: SourceId)

    /** Number of documents currently indexed for [sourceId]. */
    suspend fun countFor(sourceId: SourceId): Int

    /**
     * Forces a durability point.
     *
     * Called at sync boundaries, never per write: the backing store persists
     * lazily by design, and flushing per batch turns an incremental sync into
     * a storm of fsyncs.
     */
    suspend fun flush()

    /** Drops every document from every source. */
    suspend fun clearAll()
}
