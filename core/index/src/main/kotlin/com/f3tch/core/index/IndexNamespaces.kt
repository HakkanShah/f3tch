package com.f3tch.core.index

import com.f3tch.core.model.SourceId

/**
 * AppSearch namespaces, one per source.
 *
 * This is the mechanism that makes "forget everything Gmail told me" a single
 * cheap call instead of a query-and-delete loop: `removeAsync(query, spec)`
 * filtered to one namespace drops the whole source. Every privacy control in
 * f3tch (disable a source, revoke an account, wipe in-app content) relies on
 * it, which is why namespaces are keyed off the persisted [SourceId.key]
 * rather than anything derived.
 */
object IndexNamespaces {
    fun of(sourceId: SourceId): String = sourceId.key

    fun sourceOf(namespace: String): SourceId? = SourceId.fromKey(namespace)

    val all: List<String> = SourceId.indexed.map { it.key }
}

/** Name of the single local AppSearch database f3tch owns. */
const val F3TCH_DATABASE_NAME = "f3tch_index"
