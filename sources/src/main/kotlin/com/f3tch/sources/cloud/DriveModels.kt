package com.f3tch.sources.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Drive v3 response shapes, narrowed to the `fields` masks f3tch requests.
 *
 * Only metadata. There is deliberately no field here that could hold file
 * content, which makes the `drive.metadata.readonly` scope a structural
 * guarantee rather than a stated intention.
 */
@Serializable
internal data class DriveFileListResponse(
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    @SerialName("files") val files: List<DriveFile> = emptyList(),
)

@Serializable
internal data class DriveFile(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String? = null,
    @SerialName("mimeType") val mimeType: String? = null,
    @SerialName("modifiedTime") val modifiedTime: String? = null,
    @SerialName("size") val size: String? = null,
    @SerialName("webViewLink") val webViewLink: String? = null,
    @SerialName("iconLink") val iconLink: String? = null,
    @SerialName("trashed") val trashed: Boolean = false,
    @SerialName("owners") val owners: List<DriveUser> = emptyList(),
    @SerialName("shared") val shared: Boolean = false,
)

@Serializable
internal data class DriveUser(
    @SerialName("displayName") val displayName: String? = null,
    @SerialName("emailAddress") val emailAddress: String? = null,
)

@Serializable
internal data class DriveStartPageToken(
    @SerialName("startPageToken") val startPageToken: String,
)

@Serializable
internal data class DriveChangeListResponse(
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    @SerialName("newStartPageToken") val newStartPageToken: String? = null,
    @SerialName("changes") val changes: List<DriveChange> = emptyList(),
)

@Serializable
internal data class DriveChange(
    @SerialName("fileId") val fileId: String? = null,
    @SerialName("removed") val removed: Boolean = false,
    @SerialName("file") val file: DriveFile? = null,
)
