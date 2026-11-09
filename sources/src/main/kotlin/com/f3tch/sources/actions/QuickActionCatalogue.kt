package com.f3tch.sources.actions

/**
 * Every action a quick-action tile can hold.
 *
 * ### Why a catalogue rather than a hard-coded four
 *
 * The row is the most-seen thing in the app and what belongs on it is not a
 * decision anyone but the user can make: a tile that is perfect for one
 * person is dead space for the next. So the app ships an opinionated default
 * and lets any slot be swapped.
 *
 * @param needsService true for the ones implemented as `performGlobalAction`,
 *   which only exist while Android has the accessibility service bound. They
 *   are hidden rather than shown and failing.
 */
enum class QuickAction(
    val id: String,
    val label: String,
    val icon: String,
    val needsService: Boolean = false,
) {
    // The only one that is about searching: the usual reason to copy a
    // tracking number or an order id is to go and look it up.
    PASTE_SEARCH("paste_search", "Paste & search", "copy"),

    SCREENSHOT("screenshot", "Screenshot", "screenshot", needsService = true),
    RECENTS("recents", "Recents", "recents", needsService = true),
    LOCK("lock", "Lock", "lock", needsService = true),
    NOTIFICATIONS("notifications", "Notifications", "notifications", needsService = true),
    QUICK_SETTINGS("quick_settings", "Quick settings", "tune", needsService = true),
    SPLIT_SCREEN("split_screen", "Split screen", "split", needsService = true),
    POWER("power", "Power menu", "power", needsService = true),
    PLAY_PAUSE("play_pause", "Play / pause", "play", needsService = true),

    // Inline system panels: these open over the current app rather than
    // launching Settings, which is the whole reason they are worth a tile.
    WIFI("wifi", "Wi-Fi", "wifi"),
    VOLUME("volume", "Volume", "volume"),

    CAMERA("camera", "Camera", "camera"),
    ALARM("alarm", "Alarm", "alarm"),
    TIMER("timer", "Timer", "timer"),
    ;

    companion object {
        private val byId = entries.associateBy(QuickAction::id)

        fun fromId(id: String): QuickAction? = byId[id]

        /**
         * What a new install starts with: one search action, one capture, one
         * navigation, one that locks. Four distinct jobs rather than four
         * variations on a theme.
         */
        val DEFAULTS: List<QuickAction> = listOf(PASTE_SEARCH, SCREENSHOT, RECENTS, LOCK)

        /** Slots on the row. Fixed, so the layout cannot be made ragged. */
        const val SLOTS = 6
    }
}
