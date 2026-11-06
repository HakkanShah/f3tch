package com.f3tch.sources.cloud

import com.f3tch.core.auth.GoogleAuthManager
import com.f3tch.core.auth.GoogleScopes
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.DocumentMapper
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.GmailIndexDepth
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.core.network.NotAuthorizedException
import com.f3tch.core.network.RateLimitedException
import com.f3tch.sources.SearchSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gmail message metadata.
 *
 * ### Metadata-only by default, and that is a real guarantee
 *
 * The default scope is `gmail.metadata`, under which **Google itself refuses
 * to return message bodies** — not a case of f3tch choosing not to read them.
 * Combined with `format=METADATA` and an explicit header allowlist, what
 * reaches the device is: subject, from, to, date, labels, thread id. Searching
 * finds the message; reading it happens in Gmail.
 *
 * Snippet indexing exists ([GmailIndexDepth.WITH_SNIPPETS]) because it is
 * genuinely more useful, and it requires the broader `gmail.readonly` scope.
 * It is opt-in, and asking for it re-runs consent so the user sees the larger
 * request rather than having it folded into the first one.
 *
 * ### Delta syncing via `history.list`
 *
 * Gmail's history API is the cheap path: given the `historyId` from the last
 * pass it returns only what changed, including deletions and label moves. The
 * catch is that history is retained for a limited window — roughly a week —
 * so a device that has been offline longer gets a 404. That is handled as
 * [SyncOutcome.CURSOR_EXPIRED] rather than as an error, because the correct
 * response is a bounded rebuild, not a retry.
 *
 * ### Quota arithmetic
 *
 * Gmail bills in quota units, not requests: `messages.list` is 5 units,
 * `messages.get` is 5. Fetching metadata for N messages therefore costs ~5N
 * units, which is why the initial pass is capped at [MAX_INITIAL_MESSAGES] and
 * bounded by date rather than walking the whole mailbox. A 50,000-message
 * mailbox would be 250,000 units — inside the per-minute ceiling only if
 * spread out, and pointless when the newest few thousand are what anyone
 * searches for.
 */
@Singleton
class GmailSource @Inject constructor(
    private val api: GoogleApi,
    private val authManager: GoogleAuthManager,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SearchSource {

    override val id: SourceId = SourceId.GMAIL

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val credentials = authManager.credentials.first()
            ?: return@withContext SyncReport.skipped(id, "No Google account connected")

        val current = settings.settings.first()
        val wantSnippets = current.gmailIndexDepth == GmailIndexDepth.WITH_SNIPPETS
        val neededScope = if (wantSnippets) GoogleScopes.GMAIL_READONLY else GoogleScopes.GMAIL_METADATA

        if (!credentials.hasScope(neededScope)) {
            return@withContext SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.AUTH_REQUIRED,
                message = if (wantSnippets) {
                    "Reconnect to allow message previews"
                } else {
                    "Reconnect to grant Gmail access"
                },
            )
        }

        val started = time.elapsedNanos()
        try {
            if (cursor == null || scope == SyncScope.FULL) {
                fullSync(writer, wantSnippets, started)
            } else {
                deltaSync(cursor, writer, wantSnippets, started)
            }
        } catch (e: CursorExpiredException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.CURSOR_EXPIRED,
                message = "Gmail history window passed; will rebuild",
            )
        } catch (e: RateLimitedException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.RATE_LIMITED,
                message = e.message,
                retryAfterMillis = e.retryAfterMillis,
            )
        } catch (e: NotAuthorizedException) {
            SyncReport(
                sourceId = id,
                scope = scope,
                outcome = SyncOutcome.AUTH_REQUIRED,
                message = "Google account needs reconnecting",
            )
        } catch (e: Exception) {
            F3tchLog.w(TAG, "gmail sync failed", e)
            SyncReport.failed(id, scope, e.message ?: "Gmail sync failed")
        }
    }

    private suspend fun fullSync(
        writer: IndexWriter,
        wantSnippets: Boolean,
        startedNanos: Long,
    ): SyncReport {
        // The profile's historyId is taken first, for the same reason as
        // Drive's start token: changes during the walk fall to the next delta
        // rather than into a gap.
        val profile = api.get<GmailProfile>(
            GoogleApi.GMAIL_BASE.newBuilder()
                .addPathSegments("users/me/profile")
                .build(),
        )

        writer.clearSource(id)

        var pageToken: String? = null
        var written = 0
        var fetched = 0
        var pages = 0

        do {
            val listUrl = GoogleApi.GMAIL_BASE.newBuilder()
                .addPathSegments("users/me/messages")
                .addQueryParameter("maxResults", PAGE_SIZE.toString())
                // Bound by recency rather than walking the archive. Also
                // excludes spam and trash, which are never useful results.
                .addQueryParameter("q", "newer_than:${INITIAL_WINDOW_DAYS}d -in:spam -in:trash")
                .addQueryParameter("fields", "messages(id,threadId),nextPageToken")
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()

            val list = api.get<GmailMessageListResponse>(listUrl) ?: break
            val documents = ArrayList<IndexDocument>(list.messages.size)

            for (ref in list.messages) {
                if (fetched >= MAX_INITIAL_MESSAGES) break
                val message = fetchMetadata(ref.id) ?: continue
                fetched++
                message.toDocument(wantSnippets)?.let(documents::add)
            }

            if (documents.isNotEmpty()) written += writer.write(id, documents)
            pageToken = list.nextPageToken
            pages++
        } while (pageToken != null && pages < MAX_PAGES && fetched < MAX_INITIAL_MESSAGES)

        return SyncReport(
            sourceId = id,
            scope = SyncScope.FULL,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - startedNanos) / 1_000_000L,
            cursor = profile?.historyId,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    private suspend fun deltaSync(
        cursor: String,
        writer: IndexWriter,
        wantSnippets: Boolean,
        startedNanos: Long,
    ): SyncReport {
        var pageToken: String? = null
        var latestHistoryId = cursor
        var written = 0
        var removed = 0
        var pages = 0

        do {
            val url = GoogleApi.GMAIL_BASE.newBuilder()
                .addPathSegments("users/me/history")
                .addQueryParameter("startHistoryId", cursor)
                // Only the two change kinds that affect the index. Asking for
                // label changes as well would multiply the response for no
                // searchable difference.
                .addQueryParameter("historyTypes", "messageAdded")
                .addQueryParameter("historyTypes", "messageDeleted")
                .addQueryParameter("maxResults", HISTORY_PAGE_SIZE.toString())
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()

            val response = api.get<GmailHistoryResponse>(url) ?: break
            response.historyId?.let { latestHistoryId = it }

            val addedIds = LinkedHashSet<String>()
            val deletedIds = LinkedHashSet<String>()
            for (record in response.history) {
                record.id?.let { latestHistoryId = maxOf(latestHistoryId, it, HistoryIdComparator) }
                record.messagesAdded.forEach { it.message?.id?.let(addedIds::add) }
                record.messagesDeleted.forEach { it.message?.id?.let(deletedIds::add) }
            }
            // A message that was added and then deleted within the same window
            // should not be fetched at all.
            addedIds.removeAll(deletedIds)

            if (deletedIds.isNotEmpty()) removed += writer.remove(id, deletedIds.toList())

            val documents = ArrayList<IndexDocument>(addedIds.size)
            for (messageId in addedIds.take(MAX_DELTA_MESSAGES)) {
                val message = fetchMetadata(messageId) ?: continue
                message.toDocument(wantSnippets)?.let(documents::add)
            }
            if (documents.isNotEmpty()) written += writer.write(id, documents)

            pageToken = response.nextPageToken
            pages++
        } while (pageToken != null && pages < MAX_PAGES)

        return SyncReport(
            sourceId = id,
            scope = SyncScope.DELTA,
            documentsWritten = written,
            documentsRemoved = removed,
            durationMillis = (time.elapsedNanos() - startedNanos) / 1_000_000L,
            cursor = latestHistoryId,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    /**
     * Fetches one message's metadata.
     *
     * `format=METADATA` plus an explicit `metadataHeaders` list means Google
     * returns four headers and nothing else — not the full header block, and
     * under the metadata scope not the body either.
     */
    private suspend fun fetchMetadata(messageId: String): GmailMessage? {
        val url = GoogleApi.GMAIL_BASE.newBuilder()
            .addPathSegments("users/me/messages/$messageId")
            .addQueryParameter("format", "METADATA")
            .addQueryParameter("metadataHeaders", "Subject")
            .addQueryParameter("metadataHeaders", "From")
            .addQueryParameter("metadataHeaders", "To")
            .addQueryParameter("metadataHeaders", "Date")
            .addQueryParameter(
                "fields",
                "id,threadId,labelIds,snippet,internalDate,payload/headers",
            )
            .build()
        return runCatching { api.get<GmailMessage>(url) }
            .onFailure {
                if (it is CursorExpiredException) throw it
                F3tchLog.w(TAG, "could not fetch message metadata", it)
            }
            .getOrNull()
    }

    private companion object {
        const val TAG = "GmailSource"

        const val PAGE_SIZE = 100
        const val HISTORY_PAGE_SIZE = 200
        const val MAX_PAGES = 20

        /**
         * Initial index window. 180 days of mail is what people actually
         * search for; going further costs quota units linearly for results
         * nobody opens.
         */
        const val INITIAL_WINDOW_DAYS = 180

        /** ~5 quota units each, so 2000 messages is ~10k units spread over a pass. */
        const val MAX_INITIAL_MESSAGES = 2_000
        const val MAX_DELTA_MESSAGES = 300
    }
}

/** Gmail history ids are decimal strings larger than Long in principle. */
private object HistoryIdComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val aLong = a.toLongOrNull()
        val bLong = b.toLongOrNull()
        return when {
            aLong != null && bLong != null -> aLong.compareTo(bLong)
            a.length != b.length -> a.length.compareTo(b.length)
            else -> a.compareTo(b)
        }
    }
}

private fun maxOf(a: String, b: String, comparator: Comparator<String>): String =
    if (comparator.compare(a, b) >= 0) a else b

private fun GmailMessage.toDocument(includeSnippet: Boolean): IndexDocument? {
    val subject = header("Subject")?.takeIf { it.isNotBlank() } ?: "(no subject)"
    val from = header("From")
    val to = header("To")
    val receivedAt = internalDate?.toLongOrNull() ?: 0L

    val fromName = from?.parseDisplayName()
    val addresses = listOfNotNull(from, to)
        .flatMap { it.split(',') }
        .mapNotNull { it.parseEmailAddress() }
        .distinct()
        .take(MAX_INDEXED_ADDRESSES)

    val isUnread = "UNREAD" in labelIds
    val labelHint = when {
        "SENT" in labelIds -> "Sent"
        "DRAFT" in labelIds -> "Draft"
        isUnread -> "Unread"
        else -> null
    }

    return IndexDocument(
        id = id,
        sourceId = SourceId.GMAIL,
        category = ResultCategory.CLOUD,
        title = subject,
        subtitle = listOfNotNull(fromName ?: from, labelHint).joinToString(" · "),
        // The snippet is the only message content f3tch ever holds, and only
        // with the broader scope the user opted into.
        body = snippet?.takeIf { includeSnippet },
        keywords = TextNormalizer.indexTerms(subject, listOfNotNull(fromName, "gmail", "mail")),
        timestamp = receivedAt,
        sensitivity = Sensitivity.CONFIDENTIAL,
        launch = LaunchAction.OpenUrl(
            "https://mail.google.com/mail/u/0/#all/${threadId ?: id}",
        ),
        icon = IconRef.Builtin("mail"),
        extras = buildMap {
            if (addresses.isNotEmpty()) {
                // Indexed into the RFC822-tokenised field, so a search for a
                // display name, a local-part or a domain all match.
                put(DocumentMapper.EXTRA_EMAILS, addresses.joinToString(DocumentMapper.EMAIL_SEPARATOR))
            }
            threadId?.let { put("threadId", it) }
        },
    )
}

private const val MAX_INDEXED_ADDRESSES = 8

/** `"Ada Lovelace" <ada@example.com>` -> `Ada Lovelace`. */
private fun String.parseDisplayName(): String? {
    val trimmed = trim()
    val angle = trimmed.indexOf('<')
    if (angle <= 0) return null
    return trimmed.substring(0, angle).trim().trim('"').takeIf { it.isNotBlank() }
}

/** Extracts the bare address from either header form. */
private fun String.parseEmailAddress(): String? {
    val trimmed = trim()
    val open = trimmed.indexOf('<')
    val close = trimmed.indexOf('>')
    val candidate = if (open in 0 until close) {
        trimmed.substring(open + 1, close)
    } else {
        trimmed
    }
    return candidate.trim().takeIf { it.contains('@') && it.length in 5..254 }
}
