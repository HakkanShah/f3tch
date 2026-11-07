package com.f3tch.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What happens when a result is activated.
 *
 * Kept as data (not an `Intent`) so results can cross process/module
 * boundaries, be cached, unit-tested, and persisted in the index without
 * dragging Android framework types into the domain layer.
 */
@Immutable
@Serializable
sealed interface LaunchAction {

    /** Start an app's launcher activity. */
    @Serializable
    @SerialName("LaunchApp")
    data class LaunchApp(
        val packageName: String,
        val activityName: String? = null,
        val userHandleId: Int = 0,
    ) : LaunchAction

    /** Start a static/dynamic/pinned shortcut published by an app. */
    @Serializable
    @SerialName("LaunchShortcut")
    data class LaunchShortcut(
        val packageName: String,
        val shortcutId: String,
    ) : LaunchAction

    /** ACTION_VIEW on a content/file uri. */
    @Serializable
    @SerialName("ViewUri")
    data class ViewUri(
        val uri: String,
        val mimeType: String? = null,
    ) : LaunchAction

    /** Open a contact's detail sheet. */
    @Serializable
    @SerialName("ViewContact")
    data class ViewContact(val lookupUri: String) : LaunchAction

    /** Pre-fill the dialer (never places the call directly). */
    @Serializable
    @SerialName("Dial")
    data class Dial(val number: String) : LaunchAction

    /** Open a URL in a Custom Tab, falling back to the default browser. */
    @Serializable
    @SerialName("OpenUrl")
    data class OpenUrl(val url: String) : LaunchAction

    /** Fire a system settings intent, e.g. `Settings.ACTION_WIFI_SETTINGS`. */
    @Serializable
    @SerialName("SystemAction")
    data class SystemAction(
        val action: String,
        val dataUri: String? = null,
    ) : LaunchAction

    /** Hand a query to the configured web search engine. */
    @Serializable
    @SerialName("WebSearch")
    data class WebSearch(val query: String) : LaunchAction

    /**
     * Re-open the app a piece of in-app content was seen in. f3tch cannot deep
     * link into arbitrary third-party screens, so this is an honest
     * "open the app" plus the text copied to the clipboard for pasting into
     * that app's own search box.
     */
    @Serializable
    @SerialName("ReopenInApp")
    data class ReopenInApp(
        val packageName: String,
        val clipboardHint: String? = null,
    ) : LaunchAction

    /** Copy text to the clipboard. */
    @Serializable
    @SerialName("CopyText")
    data class CopyText(val text: String) : LaunchAction
}
