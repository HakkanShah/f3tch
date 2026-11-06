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
) {
    INSTALLED_APPS("apps", "Apps", ResultCategory.APPS, requiresNetwork = false, sensitive = false),
    APP_SHORTCUTS("shortcuts", "App shortcuts", ResultCategory.APPS, requiresNetwork = false, sensitive = false),
    DEVICE_FILES("files", "Files on device", ResultCategory.FILES, requiresNetwork = false, sensitive = true),
    CONTACTS("contacts", "Contacts", ResultCategory.PEOPLE, requiresNetwork = false, sensitive = true),
    CALL_LOG("calls", "Call history", ResultCategory.PEOPLE, requiresNetwork = false, sensitive = true),
    IN_APP_CONTENT("inapp", "In-app content", ResultCategory.IN_APP, requiresNetwork = false, sensitive = true),
    SYSTEM_ACTIONS("actions", "Settings & actions", ResultCategory.ACTIONS, requiresNetwork = false, sensitive = false),
    GOOGLE_DRIVE("drive", "Google Drive", ResultCategory.CLOUD, requiresNetwork = true, sensitive = true),
    GMAIL("gmail", "Gmail", ResultCategory.CLOUD, requiresNetwork = true, sensitive = true),
    WEB("web", "Web", ResultCategory.WEB, requiresNetwork = true, sensitive = false),
    ;

    companion object {
        private val byKey = entries.associateBy(SourceId::key)
        fun fromKey(key: String): SourceId? = byKey[key]

        /** Sources that are written into the AppSearch index (as opposed to queried live). */
        val indexed: List<SourceId> = entries.filter { it != WEB }
    }
}
