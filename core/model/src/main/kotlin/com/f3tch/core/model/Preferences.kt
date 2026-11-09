package com.f3tch.core.model

/**
 * How aggressively f3tch is allowed to spend battery keeping the index warm.
 *
 * These are the only numbers that decide background cost, so they live in one
 * place and are user-visible rather than scattered through workers.
 */
enum class BatteryProfile(
    val key: String,
    val displayName: String,
    val localSyncIntervalMinutes: Long,
    val cloudSyncIntervalMinutes: Long,
    /** Require the charger for cloud syncs. */
    val cloudRequiresCharging: Boolean,
    /** Require an unmetered network for cloud syncs. */
    val cloudRequiresUnmetered: Boolean,
    /** Upper bound on in-app content documents retained. */
    val inAppRetentionHours: Long,
) {
    /** Freshest results, highest cost. Roughly a wake-up per 15 min. */
    RESPONSIVE(
        key = "responsive",
        displayName = "Responsive",
        localSyncIntervalMinutes = 60,
        cloudSyncIntervalMinutes = 120,
        cloudRequiresCharging = false,
        cloudRequiresUnmetered = false,
        inAppRetentionHours = 72,
    ),

    /** The default: delta syncs a few times a day, nothing while low. */
    BALANCED(
        key = "balanced",
        displayName = "Balanced",
        localSyncIntervalMinutes = 240,
        cloudSyncIntervalMinutes = 360,
        cloudRequiresCharging = false,
        cloudRequiresUnmetered = true,
        inAppRetentionHours = 48,
    ),

    /** Index only while charging on Wi-Fi. Near-zero battery impact. */
    FRUGAL(
        key = "frugal",
        displayName = "Frugal",
        localSyncIntervalMinutes = 720,
        cloudSyncIntervalMinutes = 1440,
        cloudRequiresCharging = true,
        cloudRequiresUnmetered = true,
        inAppRetentionHours = 24,
    ),
    ;

    companion object {
        private val byKey = entries.associateBy(BatteryProfile::key)
        fun fromKey(key: String?): BatteryProfile = byKey[key] ?: BALANCED
    }
}

/** Where the "search the web" fallback sends the query. */
enum class WebSearchEngine(
    val key: String,
    val displayName: String,
    private val template: String,
) {
    DUCKDUCKGO("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    GOOGLE("google", "Google", "https://www.google.com/search?q=%s"),
    BING("bing", "Bing", "https://www.bing.com/search?q=%s"),
    BRAVE("brave", "Brave", "https://search.brave.com/search?q=%s"),
    STARTPAGE("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s"),
    ;

    fun urlFor(query: String): String = template.format(urlEncode(query))

    /**
     * Endpoint returning this engine's autocomplete, or null when it has none
     * that is usable without a key.
     *
     * Every one of these answers the same OpenSearch suggestions shape,
     * `["typed", ["first", "second", ...]]`, which is why one parser serves
     * them all. Brave and Startpage publish no such endpoint, so they borrow
     * DuckDuckGo's: both route their own web results through other indexes
     * anyway, and a wrong-engine completion is better than none.
     */
    fun suggestUrlFor(query: String): String {
        val q = urlEncode(query)
        return when (this) {
            GOOGLE -> "https://suggestqueries.google.com/complete/search?client=firefox&q=$q"
            BING -> "https://api.bing.com/osjson.aspx?query=$q"
            DUCKDUCKGO, BRAVE, STARTPAGE -> "https://duckduckgo.com/ac/?q=$q&type=list"
        }
    }

    private fun urlEncode(s: String): String =
        java.net.URLEncoder.encode(s, Charsets.UTF_8.name()).replace("+", "%20")

    companion object {
        private val byKey = entries.associateBy(WebSearchEngine::key)
        fun fromKey(key: String?): WebSearchEngine = byKey[key] ?: DUCKDUCKGO
    }
}

/** Gmail can be indexed at two very different privacy/utility points. */
enum class GmailIndexDepth(val key: String, val displayName: String) {
    /**
     * Default. Requests only `gmail.metadata`, so Google never returns message
     * bodies to f3tch at all — headers and labels only. Searching finds the
     * message; reading it happens in Gmail.
     */
    METADATA_ONLY("metadata", "Subjects and senders only"),

    /**
     * Requests `gmail.readonly` and additionally indexes the server-side
     * snippet (~200 chars). Strictly more useful and strictly more exposed;
     * the user opts in explicitly.
     */
    WITH_SNIPPETS("snippets", "Also index message previews"),
    ;

    companion object {
        private val byKey = entries.associateBy(GmailIndexDepth::key)
        fun fromKey(key: String?): GmailIndexDepth = byKey[key] ?: METADATA_ONLY
    }
}
