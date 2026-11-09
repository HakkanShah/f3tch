package com.f3tch.core.designsystem.icon

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.f3tch.core.designsystem.theme.F3tchTints
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SourceId
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic

/**
 * Resolves [IconRef.Builtin] names and mime types to vectors.
 *
 * Names are strings rather than an enum because they are written into the
 * index: an [IconRef] is persisted, and a new icon on a newer build must not
 * make older documents unreadable. Unknown names fall back by category.
 */
object F3tchIcons {

    val Search: ImageVector = Icons.Rounded.Search
    val Apps: ImageVector = Icons.Rounded.Apps
    val Settings: ImageVector = Icons.Rounded.Settings
    val Web: ImageVector = Icons.Rounded.Language
    val Copy: ImageVector = Icons.Rounded.ContentCopy
    val Call: ImageVector = Icons.Rounded.Call

    fun forName(name: String): ImageVector = when (name) {
        "app" -> Icons.Rounded.Apps
        "shortcut" -> Icons.Rounded.Shortcut
        "folder" -> Icons.Rounded.Folder
        "file" -> Icons.Rounded.Description
        "file_pdf" -> Icons.Rounded.PictureAsPdf
        "file_doc" -> Icons.Rounded.Article
        "file_sheet" -> Icons.Rounded.TableChart
        "file_image" -> Icons.Rounded.Image
        "file_video" -> Icons.Rounded.Videocam
        "file_audio" -> Icons.Rounded.MusicNote
        "contact" -> Icons.Rounded.Person
        "call" -> Icons.Rounded.Call
        "call_in" -> Icons.Rounded.CallReceived
        "call_out" -> Icons.Rounded.CallMade
        "call_missed" -> Icons.Rounded.CallMissed
        "mail" -> Icons.Rounded.Mail
        "cloud" -> Icons.Rounded.Cloud
        "settings" -> Icons.Rounded.Settings
        "web" -> Icons.Rounded.Language
        "suggest" -> Icons.Rounded.TrendingUp
        "screenshot" -> Icons.Rounded.Screenshot
        "recents" -> Icons.Rounded.Layers
        "lock" -> Icons.Rounded.Lock
        "notifications" -> Icons.Rounded.Notifications
        "tune" -> Icons.Rounded.Tune
        "split" -> Icons.Rounded.VerticalSplit
        "power" -> Icons.Rounded.PowerSettingsNew
        "play" -> Icons.Rounded.PlayArrow
        "wifi" -> Icons.Rounded.Wifi
        "volume" -> Icons.Rounded.VolumeUp
        "camera" -> Icons.Rounded.PhotoCamera
        "alarm" -> Icons.Rounded.Alarm
        "timer" -> Icons.Rounded.Timer
        "bluetooth" -> Icons.Rounded.Bluetooth
        "dnd" -> Icons.Rounded.DoNotDisturbOn
        "airplane" -> Icons.Rounded.AirplanemodeActive
        "battery" -> Icons.Rounded.BatterySaver
        "display" -> Icons.Rounded.Brightness6
        "back" -> Icons.Rounded.ArrowBack
        "home" -> Icons.Rounded.Home
        "calendar" -> Icons.Rounded.CalendarMonth
        "calculator" -> Icons.Rounded.Calculate
        "maps" -> Icons.Rounded.Map
        "mic" -> Icons.Rounded.Mic
        "copy" -> Icons.Rounded.ContentCopy
        else -> Icons.Rounded.Description
    }

    fun forCategory(category: ResultCategory): ImageVector = when (category) {
        ResultCategory.APPS -> Icons.Rounded.Apps
        ResultCategory.ACTIONS -> Icons.Rounded.Settings
        ResultCategory.PEOPLE -> Icons.Rounded.Person
        ResultCategory.FILES -> Icons.Rounded.Description
        ResultCategory.IN_APP -> Icons.Rounded.Article
        ResultCategory.CLOUD -> Icons.Rounded.Cloud
        ResultCategory.WEB -> Icons.Rounded.Language
    }

    /**
     * The tint for a category.
     *
     * Assigned here rather than at each call site so the four hues stay a
     * set. Adjacent categories in the display order get different hues, which
     * is the point — a list where every tile is the same colour is no better
     * than no tiles at all.
     */
    fun tintFor(category: ResultCategory): Color = when (category) {
        ResultCategory.APPS -> F3tchTints.Amber
        ResultCategory.ACTIONS -> F3tchTints.Amber
        ResultCategory.PEOPLE -> F3tchTints.Sage
        ResultCategory.FILES -> F3tchTints.Clay
        ResultCategory.IN_APP -> F3tchTints.Teal
        ResultCategory.CLOUD -> F3tchTints.Teal
        ResultCategory.WEB -> F3tchTints.Sage
    }

    /** Per-source icon, used by the settings list. */
    fun forSource(sourceId: SourceId): ImageVector = when (sourceId) {
        SourceId.INSTALLED_APPS -> Icons.Rounded.Apps
        SourceId.APP_SHORTCUTS -> Icons.Rounded.Shortcut
        SourceId.DEVICE_FILES -> Icons.Rounded.PhotoLibrary
        SourceId.INDEXED_FOLDERS -> Icons.Rounded.Folder
        SourceId.CONTACTS -> Icons.Rounded.Person
        SourceId.CALL_LOG -> Icons.Rounded.Call
        SourceId.IN_APP_CONTENT -> Icons.Rounded.Article
        SourceId.SYSTEM_ACTIONS -> Icons.Rounded.Settings
        SourceId.GOOGLE_DRIVE -> Icons.Rounded.Cloud
        SourceId.GMAIL -> Icons.Rounded.Mail
        SourceId.WEB -> Icons.Rounded.Language
        SourceId.WEB_SUGGEST -> Icons.Rounded.TrendingUp
    }

    fun tintFor(sourceId: SourceId): Color = tintFor(sourceId.category)

    /** Icons for the overlay section, which has no source behind it. */
    val Bubble: ImageVector = Icons.Rounded.BubbleChart
    val Blur: ImageVector = Icons.Rounded.BlurOn
    val HiddenFromCapture: ImageVector = Icons.Rounded.VisibilityOff
    val Battery: ImageVector = Icons.Rounded.Bolt

    /** Picks a file icon from a mime type, falling back to a generic document. */
    fun forMimeType(mimeType: String?): ImageVector {
        val mime = mimeType?.lowercase() ?: return Icons.Rounded.Description
        return when {
            mime.startsWith("image/") -> Icons.Rounded.Image
            mime.startsWith("video/") -> Icons.Rounded.Videocam
            mime.startsWith("audio/") -> Icons.Rounded.MusicNote
            mime == "application/pdf" -> Icons.Rounded.PictureAsPdf
            mime.contains("spreadsheet") || mime.contains("excel") || mime == "text/csv" ->
                Icons.Rounded.TableChart
            mime.contains("word") || mime.contains("document") -> Icons.Rounded.Article
            mime == "vnd.android.document/directory" || mime.contains("folder") ->
                Icons.Rounded.Folder
            else -> Icons.Rounded.Description
        }
    }
}
