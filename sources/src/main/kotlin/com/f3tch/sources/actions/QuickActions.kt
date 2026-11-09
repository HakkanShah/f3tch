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
 * Builds the quick-action row from the user's chosen tiles.
 *
 * The overlay is opened far more often than it is typed into, so what sits on
 * it before a query is the app's most-seen UI by a wide margin — and what
 * belongs there is not a decision the app can make for everyone. It ships a
 * default four and any slot can be swapped from the catalogue.
 */
@Singleton
class QuickActions @Inject constructor() {

    /**
     * @param chosen ids the user has picked, in order. Empty means untouched,
     *   and gets the defaults.
     * @param serviceBound whether the accessibility service is bound. Actions
     *   that need it are dropped rather than shown and failing.
     */
    fun row(chosen: List<String>, serviceBound: Boolean): List<SearchResult> {
        val actions = chosen
            .mapNotNull(QuickAction::fromId)
            .ifEmpty { QuickAction.DEFAULTS }
            .filter { serviceBound || !it.needsService }
        return actions.map(::row)
    }

    /**
     * Everything that could go in a slot, for the picker.
     *
     * Unavailable actions are listed too, so the picker can grey them out and
     * say why: silently omitting them leaves the user wondering where the
     * screenshot tile went.
     */
    fun catalogue(): List<QuickAction> = QuickAction.entries

    private fun row(action: QuickAction) = SearchResult(
        id = action.id,
        sourceId = SourceId.SYSTEM_ACTIONS,
        category = ResultCategory.ACTIONS,
        title = action.label,
        icon = IconRef.Builtin(action.icon),
        launch = LaunchAction.SystemAction(PREFIX + action.id),
        sensitivity = Sensitivity.PUBLIC,
    )

    companion object {
        /**
         * Carried on [LaunchAction.SystemAction], whose payload is otherwise
         * a `Settings.ACTION_*` intent name. The prefix is what tells the
         * launcher to perform something rather than start an activity, and it
         * is namespaced so it can never collide with a real intent action.
         */
        const val PREFIX = "f3tch.device."

        fun actionOf(payload: String): QuickAction? =
            payload.removePrefix(PREFIX).let(QuickAction::fromId)
    }
}
