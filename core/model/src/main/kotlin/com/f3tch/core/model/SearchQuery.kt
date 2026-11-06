package com.f3tch.core.model

/**
 * A parsed query.
 *
 * [raw] is exactly what the user typed; [normalized] and [tokens] are what the
 * matcher sees. Keeping both means the UI can echo the user's own text while
 * the index sees a canonical form.
 */
data class SearchQuery(
    val raw: String,
    val normalized: String,
    val tokens: List<String>,
    val filters: QueryFilters = QueryFilters(),
) {
    val isBlank: Boolean get() = normalized.isEmpty()

    /** A single short token is the common "launch an app" case. */
    val looksLikeAppLaunch: Boolean
        get() = tokens.size == 1 && tokens[0].length <= 12 && filters.isEmpty

    companion object {
        val Empty = SearchQuery(raw = "", normalized = "", tokens = emptyList())
    }
}

/**
 * Structured narrowing extracted from operators in the query text.
 *
 * Supported operators, chosen to match what people already type into Gmail and
 * Drive so there is nothing new to learn:
 *
 *  * `in:apps`, `in:files`, `in:drive`, `in:gmail`, `in:people`, `in:web`
 *  * `from:alice`
 *  * `type:pdf`
 *  * `after:2026-01-01`, `before:2026-03-01`
 */
data class QueryFilters(
    val categories: Set<ResultCategory> = emptySet(),
    val sources: Set<SourceId> = emptySet(),
    val from: String? = null,
    val fileType: String? = null,
    val afterEpochMillis: Long? = null,
    val beforeEpochMillis: Long? = null,
) {
    val isEmpty: Boolean
        get() = categories.isEmpty() && sources.isEmpty() && from == null &&
            fileType == null && afterEpochMillis == null && beforeEpochMillis == null

    fun allows(category: ResultCategory): Boolean =
        categories.isEmpty() || category in categories

    fun allows(source: SourceId): Boolean =
        (sources.isEmpty() || source in sources) && allows(source.category)

    fun allows(timestamp: Long): Boolean {
        if (timestamp <= 0L) return afterEpochMillis == null && beforeEpochMillis == null
        afterEpochMillis?.let { if (timestamp < it) return false }
        beforeEpochMillis?.let { if (timestamp > it) return false }
        return true
    }
}
