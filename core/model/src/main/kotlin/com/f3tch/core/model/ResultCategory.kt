package com.f3tch.core.model

/**
 * The buckets the unified result list is grouped into, in display order.
 *
 * [defaultWeight] is a coarse prior applied by the ranker before any
 * personalisation: launching an app is the overwhelmingly common intent in a
 * launcher-style search box, so apps outrank a same-score file.
 *
 * [softCap] bounds how many rows a single category may contribute, so one
 * chatty source can never crowd out the rest.
 */
enum class ResultCategory(
    val key: String,
    val displayName: String,
    val defaultWeight: Float,
    val softCap: Int,
) {
    APPS("apps", "Apps", defaultWeight = 1.30f, softCap = 6),
    ACTIONS("actions", "Actions", defaultWeight = 1.15f, softCap = 4),
    PEOPLE("people", "People", defaultWeight = 1.10f, softCap = 5),
    FILES("files", "Files", defaultWeight = 1.00f, softCap = 6),
    IN_APP("in_app", "In apps", defaultWeight = 0.95f, softCap = 5),
    CLOUD("cloud", "Drive & Gmail", defaultWeight = 0.90f, softCap = 6),
    // Seven: the "search the web for this" row plus up to six completions.
    // At two the fallback row took one slot and exactly one suggestion fitted
    // in the other, which is not an autocomplete, it is a rounding error.
    WEB("web", "Web", defaultWeight = 0.20f, softCap = 7),
    ;

    companion object {
        private val byKey = entries.associateBy(ResultCategory::key)
        fun fromKey(key: String): ResultCategory? = byKey[key]
        val displayOrder: List<ResultCategory> = entries.toList()
    }
}
