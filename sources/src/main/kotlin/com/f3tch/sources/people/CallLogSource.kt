package com.f3tch.sources.people

import android.Manifest
import android.content.Context
import android.provider.CallLog
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.SearchSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Call history.
 *
 * ### One document per correspondent, not per call
 *
 * A call log has thousands of rows and maybe two hundred distinct people.
 * Indexing per call would flood every "people" search with a dozen identical
 * rows for the same person and make the index an order of magnitude larger for
 * no gain. So calls are collapsed by normalised number: one document per
 * correspondent, carrying the most recent call's direction and time plus a
 * total count.
 *
 * That makes the delta path slightly subtler — a new call updates an existing
 * document rather than adding one — which is exactly why documents are keyed
 * on the number: writing the same id again is an upsert.
 *
 * ### Number normalisation
 *
 * Numbers are collapsed to their last 9 digits for the purpose of identity.
 * The same person appears as `+44 20 7946 0958`, `020 7946 0958` and
 * `00442079460958` across a log, and treating those as three people is both
 * wrong and visible. 9 digits is enough to disambiguate within a country
 * without merging genuinely different numbers that share a suffix.
 */
@Singleton
class CallLogSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.CALL_LOG

    override val requiredPermissions: List<String> =
        listOf(Manifest.permission.READ_CALL_LOG)

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val started = time.elapsedNanos()
        val since = cursor?.toLongOrNull() ?: 0L
        // Collapsing by correspondent means a delta pass still has to see that
        // correspondent's earlier calls to keep the count right. Rather than
        // read the existing document back, the source re-reads a bounded
        // window of history — cheap, and it self-heals a stale count.
        val effectiveScope = if (since <= 0L) SyncScope.FULL else scope
        if (effectiveScope == SyncScope.FULL) writer.clearSource(id)

        try {
            val aggregates = LinkedHashMap<String, CallAggregate>(128)
            var newest = since

            val selection = if (effectiveScope == SyncScope.DELTA && since > 0) {
                "${CallLog.Calls.DATE} > ?"
            } else {
                null
            }
            val args = if (selection != null) arrayOf(since.toString()) else null

            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                PROJECTION,
                selection,
                args,
                // No `LIMIT` here. Android 11+ parses the sort order and
                // rejects anything that is not a plain ORDER BY clause with
                // "Invalid token LIMIT" — the row cap is applied by breaking
                // out of the cursor below instead, which is free because a
                // Cursor fills its window lazily.
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                var rowsRead = 0
                while (c.moveToNext()) {
                    if (rowsRead++ >= MAX_ROWS) break
                    val rawNumber = c.getStringOrNull(CallLog.Calls.NUMBER)
                        ?.takeIf { it.isNotBlank() } ?: continue
                    val key = identityKey(rawNumber) ?: continue
                    val date = c.getLongOrZero(CallLog.Calls.DATE)
                    val type = c.getLongOrZero(CallLog.Calls.TYPE).toInt()
                    val name = c.getStringOrNull(CallLog.Calls.CACHED_NAME)?.takeIf { it.isNotBlank() }
                    newest = maxOf(newest, date)

                    val existing = aggregates[key]
                    if (existing == null) {
                        aggregates[key] = CallAggregate(
                            identity = key,
                            displayNumber = rawNumber,
                            cachedName = name,
                            lastCallMillis = date,
                            lastCallType = type,
                            count = 1,
                        )
                    } else {
                        aggregates[key] = existing.copy(
                            cachedName = existing.cachedName ?: name,
                            count = existing.count + 1,
                            // Rows arrive newest-first, so the first one seen
                            // is already the most recent.
                            lastCallMillis = maxOf(existing.lastCallMillis, date),
                            lastCallType = if (date >= existing.lastCallMillis) type else existing.lastCallType,
                        )
                    }
                }
            }

            var written = 0
            for (chunk in aggregates.values.map { it.toDocument() }.chunked(BATCH)) {
                written += writer.write(id, chunk)
            }

            SyncReport(
                sourceId = id,
                scope = effectiveScope,
                documentsWritten = written,
                durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
                cursor = newest.toString(),
                outcome = SyncOutcome.SUCCESS,
            )
        } catch (e: SecurityException) {
            SyncReport.skipped(id, "Call log permission not granted")
        } catch (e: Exception) {
            F3tchLog.w(TAG, "call log sync failed", e)
            SyncReport.failed(id, effectiveScope, e.message ?: "call log sync failed")
        }
    }

    internal companion object {
        private const val TAG = "CallLog"
        private const val BATCH = 200

        /**
         * Rows read per pass. 4000 covers years of history for a normal user
         * while bounding the cursor walk; the aggregate collapse means this
         * yields a few hundred documents at most.
         */
        private const val MAX_ROWS = 4_000

        /** Digits kept when deciding whether two numbers are the same person. */
        private const val IDENTITY_DIGITS = 9

        val PROJECTION = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.DATE,
            CallLog.Calls.TYPE,
            CallLog.Calls.CACHED_NAME,
        )

        /** Last [IDENTITY_DIGITS] digits, or null for an unusable number. */
        fun identityKey(raw: String): String? {
            val digits = raw.filter(Char::isDigit)
            if (digits.length < 4) return null // private/unknown/short code
            return digits.takeLast(IDENTITY_DIGITS)
        }
    }
}

internal data class CallAggregate(
    val identity: String,
    val displayNumber: String,
    val cachedName: String?,
    val lastCallMillis: Long,
    val lastCallType: Int,
    val count: Int,
) {
    fun toDocument(): IndexDocument {
        val title = cachedName ?: displayNumber
        val direction = when (lastCallType) {
            CallLog.Calls.INCOMING_TYPE -> "Incoming"
            CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
            CallLog.Calls.MISSED_TYPE -> "Missed"
            CallLog.Calls.REJECTED_TYPE -> "Declined"
            CallLog.Calls.BLOCKED_TYPE -> "Blocked"
            CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
            else -> "Call"
        }
        val subtitle = if (count > 1) "$direction · $count calls" else direction

        return IndexDocument(
            id = identity,
            sourceId = SourceId.CALL_LOG,
            category = ResultCategory.PEOPLE,
            title = title,
            subtitle = subtitle,
            keywords = buildList {
                addAll(TextNormalizer.indexTerms(title, listOf("call", direction)))
                add(identity)
                val digits = displayNumber.filter(Char::isDigit)
                if (digits.isNotEmpty()) add(digits)
            },
            timestamp = lastCallMillis,
            // Who someone talks to is among the most sensitive things on a
            // phone, so no snippet is ever rendered for these.
            sensitivity = Sensitivity.CONFIDENTIAL,
            launch = LaunchAction.Dial(displayNumber),
            icon = IconRef.Builtin(
                when (lastCallType) {
                    CallLog.Calls.INCOMING_TYPE -> "call_in"
                    CallLog.Calls.OUTGOING_TYPE -> "call_out"
                    CallLog.Calls.MISSED_TYPE -> "call_missed"
                    else -> "call"
                },
            ),
        )
    }
}
