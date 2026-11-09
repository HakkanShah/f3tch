package com.f3tch.core.model

/**
 * Every indexable or queryable origin f3tch knows about.
 *
 * The [key] is persisted (AppSearch namespaces, Room rows, DataStore keys), so
 * it must never change once shipped — rename the enum constant if you must,
 * but leave the key alone.
 */
enum class SourceId(
    val key: String,
    val displayName: String,
    val category: ResultCategory,
    /** True when the source needs network access to sync. */
    val requiresNetwork: Boolean,
    /** True when the source handles personal content needing explicit consent. */
    val sensitive: Boolean,
    /**
     * True when this source's documents carry real body text worth quoting.
     *
     * Only these may show an index snippet. Everything else gets its own
     * subtitle instead, because AppSearch snippets whichever property matched
     * — and for a file that property is the normalised keyword list, so a
     * search for "reel" subtitled the result "reelaudio 10070" rather than
     * telling the user which folder it was in.
     */
    val hasBodyText: Boolean = false,
) {
    INSTALLED_APPS("apps", "Apps", ResultCategory.APPS, requiresNetwork = false, sensitive = false),
    APP_SHORTCUTS("shortcuts", "App shortcuts", ResultCategory.APPS, requiresNetwork = false, sensitive = false),
    DEVICE_FILES("files", "Files on device", ResultCategory.FILES, requiresNetwork = false, sensitive = true),

    /**
     * Folders the user has explicitly handed over with the system folder
     * picker, walked through the Storage Access Framework.
     *
     * Separate from [DEVICE_FILES] because it answers a question MediaStore
     * cannot. On Android 13 and up the media permissions grant access to
     * images, video and audio only, so a PDF in Documents or a spreadsheet in
     * Downloads is invisible to a MediaStore query no matter how it is
     * written. The only route to those files that does not involve
     * MANAGE_EXTERNAL_STORAGE is the user pointing at a folder themselves.
     *
     * It also scans by walking a tree rather than by querying a generation
     * counter, so it cannot share the other source's cursor.
     */
    INDEXED_FOLDERS("folders", "Chosen folders", ResultCategory.FILES, requiresNetwork = false, sensitive = true),
    CONTACTS("contacts", "Contacts", ResultCategory.PEOPLE, requiresNetwork = false, sensitive = true),
    CALL_LOG("calls", "Call history", ResultCategory.PEOPLE, requiresNetwork = false, sensitive = true),
    IN_APP_CONTENT("inapp", "In-app content", ResultCategory.IN_APP, requiresNetwork = false, sensitive = true, hasBodyText = true),
    SYSTEM_ACTIONS("actions", "Settings & actions", ResultCategory.ACTIONS, requiresNetwork = false, sensitive = false),
    GOOGLE_DRIVE("drive", "Google Drive", ResultCategory.CLOUD, requiresNetwork = true, sensitive = true, hasBodyText = true),
    GMAIL("gmail", "Gmail", ResultCategory.CLOUD, requiresNetwork = true, sensitive = true, hasBodyText = true),
    WEB("web", "Web", ResultCategory.WEB, requiresNetwork = true, sensitive = false),

    /**
     * Autocomplete from the chosen web engine. Separate from [WEB] because it
     * is the only source that sends what the user is typing off the device,
     * so it needs its own switch and its own line in the privacy screen.
     */
    WEB_SUGGEST("suggest", "Search suggestions", ResultCategory.WEB, requiresNetwork = true, sensitive = false),
    ;

    companion object {
        private val byKey = entries.associateBy(SourceId::key)
        fun fromKey(key: String): SourceId? = byKey[key]

        /** Sources that are written into the AppSearch index (as opposed to queried live). */
        val indexed: List<SourceId> = entries.filter { it != WEB && it != WEB_SUGGEST }
    }
}
