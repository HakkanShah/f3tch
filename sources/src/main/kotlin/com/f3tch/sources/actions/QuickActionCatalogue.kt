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

    INTERNET("internet", "Internet", "wifi"),
    BLUETOOTH("bluetooth", "Bluetooth", "bluetooth"),
    DND("dnd", "Do not disturb", "dnd"),
    AIRPLANE("airplane", "Airplane mode", "airplane"),
    BATTERY_SAVER("battery_saver", "Battery saver", "battery"),
    DISPLAY("display", "Display", "display"),

    BACK("back", "Back", "back", needsService = true),
    HOME("home", "Home", "home", needsService = true),

    CAMERA("camera", "Camera", "camera"),
    ALARM("alarm", "Alarm", "alarm"),
    TIMER("timer", "Timer", "timer"),
    DIAL("dial", "Dialler", "call"),
    BROWSER("browser", "Browser", "web"),
    CALENDAR("calendar", "Calendar", "calendar"),
    CALCULATOR("calculator", "Calculator", "calculator"),
    MAPS("maps", "Maps", "maps"),
    CONTACTS("contacts", "Contacts", "contact"),
    GALLERY("gallery", "Gallery", "file_image"),
    MUSIC("music", "Music", "file_audio"),
    VOICE("voice", "Voice search", "mic"),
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

        /**
         * How many of the user's chosen actions lead the row.
         *
         * The row is no longer limited to these: everything in the catalogue
         * follows, so nothing is unreachable. These are simply the ones that
         * land where the thumb already is, which is the only part of the row
         * that benefits from being chosen rather than discovered.
         */
        const val LEAD_SLOTS = 4
    }
}
