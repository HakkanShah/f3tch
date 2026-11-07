package com.f3tch.sources.actions

import com.f3tch.core.model.IconRef
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The handful of device actions worth a permanent tile in the zero state.
 *
 * The overlay is opened far more often than it is typed into, so the things
 * on it before a query are the app's most-used UI by a wide margin. A torch
 * you can reach without finding the torch is the clearest case of what this
 * surface is for.
 *
 * Deliberately short. Every tile here is one the user did not choose, pushing
 * down rows ranked from what they actually do, so the bar for adding one is
 * that it is both universally wanted and awkward to reach otherwise.
 */
@Singleton
class QuickActions @Inject constructor(
    private val deviceActions: DeviceActions,
) {

    /**
     * @param canScreenshot whether the accessibility service is bound; taking
     *   a screenshot is a method on that service and does not exist without
     *   it, so the tile is hidden rather than shown and failing.
     */
    fun available(canScreenshot: Boolean): List<SearchResult> = buildList {
        if (deviceActions.hasTorch) {
            add(row(ACTION_TORCH, "Torch", "flashlight"))
        }
        if (canScreenshot) {
            add(row(ACTION_SCREENSHOT, "Screenshot", "screenshot"))
        }
    }

    private fun row(action: String, label: String, icon: String) = SearchResult(
        id = action,
        sourceId = SourceId.SYSTEM_ACTIONS,
        category = ResultCategory.ACTIONS,
        title = label,
        icon = IconRef.Builtin(icon),
        launch = LaunchAction.SystemAction(action),
        sensitivity = Sensitivity.PUBLIC,
    )

    companion object {
        /**
         * Carried on [LaunchAction.SystemAction], whose payload is otherwise
         * a `Settings.ACTION_*` intent name. The prefix is what tells the
         * launcher to perform something rather than start an activity, and it
         * is namespaced so it can never collide with a real intent action.
         */
        const val ACTION_TORCH = "f3tch.device.TORCH"
        const val ACTION_SCREENSHOT = "f3tch.device.SCREENSHOT"

        const val PREFIX = "f3tch.device."
    }
}
