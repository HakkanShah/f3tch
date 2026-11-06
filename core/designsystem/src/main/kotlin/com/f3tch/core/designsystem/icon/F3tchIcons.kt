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
import androidx.compose.ui.graphics.vector.ImageVector
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.ResultCategory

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
