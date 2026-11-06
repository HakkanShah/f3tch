package com.f3tch.sources.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Gmail v1 response shapes.
 *
 * [GmailMessage.payload] carries only `headers`, because every request uses
 * `format=METADATA`. Under the `gmail.metadata` scope Google refuses to return
 * bodies at all, so there is nothing for a body field to hold — the omission
 * is enforced server-side, not merely by this type.
 */
@Serializable
internal data class GmailProfile(
    @SerialName("emailAddress") val emailAddress: String? = null,
    @SerialName("historyId") val historyId: String? = null,
    @SerialName("messagesTotal") val messagesTotal: Int = 0,
)

@Serializable
internal data class GmailMessageListResponse(
    @SerialName("messages") val messages: List<GmailMessageRef> = emptyList(),
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    @SerialName("resultSizeEstimate") val resultSizeEstimate: Int = 0,
)

@Serializable
internal data class GmailMessageRef(
    @SerialName("id") val id: String,
    @SerialName("threadId") val threadId: String? = null,
)

@Serializable
internal data class GmailMessage(
    @SerialName("id") val id: String,
    @SerialName("threadId") val threadId: String? = null,
    @SerialName("labelIds") val labelIds: List<String> = emptyList(),
    @SerialName("snippet") val snippet: String? = null,
    @SerialName("internalDate") val internalDate: String? = null,
    @SerialName("payload") val payload: GmailPayload? = null,
) {
    fun header(name: String): String? =
        payload?.headers?.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value
}

@Serializable
internal data class GmailPayload(
    @SerialName("headers") val headers: List<GmailHeader> = emptyList(),
)

@Serializable
internal data class GmailHeader(
    @SerialName("name") val name: String,
    @SerialName("value") val value: String? = null,
)

@Serializable
internal data class GmailHistoryResponse(
    @SerialName("history") val history: List<GmailHistoryRecord> = emptyList(),
    @SerialName("nextPageToken") val nextPageToken: String? = null,
    @SerialName("historyId") val historyId: String? = null,
)

@Serializable
internal data class GmailHistoryRecord(
    @SerialName("id") val id: String? = null,
    @SerialName("messagesAdded") val messagesAdded: List<GmailHistoryMessage> = emptyList(),
    @SerialName("messagesDeleted") val messagesDeleted: List<GmailHistoryMessage> = emptyList(),
)

@Serializable
internal data class GmailHistoryMessage(
    @SerialName("message") val message: GmailMessageRef? = null,
)
