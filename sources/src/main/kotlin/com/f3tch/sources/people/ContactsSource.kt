package com.f3tch.sources.people

import android.Manifest
import android.content.Context
import android.database.Cursor
import android.provider.ContactsContract
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.DocumentMapper
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SecondaryAction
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
 * Contacts.
 *
 * ### Three queries, not N+1
 *
 * The naive implementation queries the contacts table, then for each contact
 * queries its phone numbers and emails — hundreds of Binder round trips for a
 * normal address book, on a background thread that is holding a wakelock-free
 * budget. Instead this does exactly three bulk queries (contacts, all phones,
 * all emails) and joins them in memory on `CONTACT_ID`. For 500 contacts that
 * is 3 cursors instead of 1001.
 *
 * ### Delta syncing
 *
 * `CONTACT_LAST_UPDATED_TIMESTAMP` is maintained by the provider and is exactly
 * the right cursor. Deletions are invisible to it, so — as with files — the
 * periodic full pass reconciles.
 *
 * ### What is indexed
 *
 * Names, numbers, addresses and the organisation. Not notes, not postal
 * addresses, not birthdays, not relationship fields: none of those are things
 * people search a launcher for, and each would be extra personal data at rest
 * for no benefit.
 */
@Singleton
class ContactsSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.CONTACTS

    override val requiredPermissions: List<String> =
        listOf(Manifest.permission.READ_CONTACTS)

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = withContext(ioDispatcher) {
        val started = time.elapsedNanos()
        val since = cursor?.toLongOrNull() ?: 0L
        val effectiveScope = if (since <= 0L) SyncScope.FULL else scope

        if (effectiveScope == SyncScope.FULL) writer.clearSource(id)

        try {
            val phones = loadPhones()
            val emails = loadEmails()
            val (documents, newest) = loadContacts(effectiveScope, since, phones, emails)

            var written = 0
            for (chunk in documents.chunked(BATCH)) {
                written += writer.write(id, chunk)
            }

            SyncReport(
                sourceId = id,
                scope = effectiveScope,
                documentsWritten = written,
                durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
                cursor = maxOf(newest, since).toString(),
                outcome = SyncOutcome.SUCCESS,
            )
        } catch (e: SecurityException) {
            SyncReport.skipped(id, "Contacts permission not granted")
        } catch (e: Exception) {
            F3tchLog.w(TAG, "contacts sync failed", e)
            SyncReport.failed(id, effectiveScope, e.message ?: "contacts sync failed")
        }
    }

    private fun loadContacts(
        scope: SyncScope,
        since: Long,
        phones: Map<Long, List<String>>,
        emails: Map<Long, List<String>>,
    ): Pair<List<IndexDocument>, Long> {
        val selection = StringBuilder("${ContactsContract.Contacts.IN_VISIBLE_GROUP} = 1")
        val args = ArrayList<String>(1)
        if (scope == SyncScope.DELTA && since > 0) {
            selection.append(" AND ${ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP} > ?")
            args += since.toString()
        }

        val out = ArrayList<IndexDocument>(128)
        var newest = since

        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            CONTACT_PROJECTION,
            selection.toString(),
            args.toTypedArray().takeIf { it.isNotEmpty() },
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val contactId = c.getLongOrZero(ContactsContract.Contacts._ID)
                if (contactId == 0L) continue
                val name = c.getStringOrNull(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    ?.takeIf { it.isNotBlank() } ?: continue
                val lookupKey = c.getStringOrNull(ContactsContract.Contacts.LOOKUP_KEY) ?: continue
                val updated = c.getLongOrZero(ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP)
                val starred = c.getLongOrZero(ContactsContract.Contacts.STARRED) == 1L
                newest = maxOf(newest, updated)

                val numbers = phones[contactId].orEmpty()
                val addresses = emails[contactId].orEmpty()
                val lookupUri = ContactsContract.Contacts
                    .getLookupUri(contactId, lookupKey)
                    ?.toString() ?: continue

                out += buildDocument(
                    contactId = contactId,
                    name = name,
                    lookupUri = lookupUri,
                    numbers = numbers,
                    emails = addresses,
                    updatedMillis = updated,
                    starred = starred,
                )
                if (out.size >= MAX_CONTACTS) break
            }
        }
        return out to newest
    }

    private fun buildDocument(
        contactId: Long,
        name: String,
        lookupUri: String,
        numbers: List<String>,
        emails: List<String>,
        updatedMillis: Long,
        starred: Boolean,
    ): IndexDocument {
        val primaryNumber = numbers.firstOrNull()
        val secondary = buildList {
            if (primaryNumber != null) {
                add(
                    SecondaryAction(
                        id = "call",
                        label = "Call",
                        iconName = "call",
                        launch = LaunchAction.Dial(primaryNumber),
                    ),
                )
                add(
                    SecondaryAction(
                        id = "copy_number",
                        label = "Copy number",
                        iconName = "copy",
                        launch = LaunchAction.CopyText(primaryNumber),
                    ),
                )
            }
        }

        return IndexDocument(
            id = contactId.toString(),
            sourceId = SourceId.CONTACTS,
            category = ResultCategory.PEOPLE,
            title = name,
            subtitle = primaryNumber ?: emails.firstOrNull(),
            keywords = buildKeywords(name, numbers, emails, starred),
            timestamp = updatedMillis,
            sensitivity = Sensitivity.PERSONAL,
            launch = LaunchAction.ViewContact(lookupUri),
            icon = IconRef.Monogram(monogramFor(name)),
            extras = buildMap {
                if (emails.isNotEmpty()) {
                    put(DocumentMapper.EXTRA_EMAILS, emails.joinToString(DocumentMapper.EMAIL_SEPARATOR))
                }
                if (primaryNumber != null) put(EXTRA_PRIMARY_NUMBER, primaryNumber)
                if (secondary.isNotEmpty()) put(EXTRA_HAS_CALL, "1")
            },
        )
    }

    /**
     * Phone numbers are indexed in several forms because people search them in
     * several forms: as typed, digits-only, and the last 7 digits (what you
     * remember of a number you half-know).
     */
    private fun buildKeywords(
        name: String,
        numbers: List<String>,
        emails: List<String>,
        starred: Boolean,
    ): List<String> {
        val terms = LinkedHashSet<String>()
        terms += TextNormalizer.indexTerms(name)
        numbers.forEach { raw ->
            val digits = raw.filter(Char::isDigit)
            if (digits.isNotEmpty()) {
                terms += digits
                if (digits.length > 7) terms += digits.takeLast(7)
            }
        }
        emails.forEach { address ->
            terms += TextNormalizer.normalize(address)
            address.substringBefore('@').takeIf { it.isNotBlank() }?.let {
                terms += TextNormalizer.tokenize(it)
            }
        }
        if (starred) terms += "favourite"
        return terms.filter { it.isNotBlank() }
    }

    private fun loadPhones(): Map<Long, List<String>> =
        loadDataColumn(
            uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            idColumn = ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            valueColumn = ContactsContract.CommonDataKinds.Phone.NUMBER,
        )

    private fun loadEmails(): Map<Long, List<String>> =
        loadDataColumn(
            uri = ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            idColumn = ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            valueColumn = ContactsContract.CommonDataKinds.Email.ADDRESS,
        )

    /** One bulk query, grouped in memory. See the class doc on N+1. */
    private fun loadDataColumn(
        uri: android.net.Uri,
        idColumn: String,
        valueColumn: String,
    ): Map<Long, List<String>> {
        val out = HashMap<Long, MutableList<String>>()
        runCatching {
            context.contentResolver.query(uri, arrayOf(idColumn, valueColumn), null, null, null)
                ?.use { c ->
                    while (c.moveToNext()) {
                        val contactId = c.getLongOrZero(idColumn)
                        val value = c.getStringOrNull(valueColumn)?.takeIf { it.isNotBlank() }
                        if (contactId != 0L && value != null) {
                            val list = out.getOrPut(contactId) { ArrayList(2) }
                            // A contact commonly has the same number twice
                            // (mobile + WhatsApp), and duplicates would both
                            // bloat keywords and show twice in the subtitle.
                            if (value !in list && list.size < MAX_VALUES_PER_CONTACT) list += value
                        }
                    }
                }
        }
        return out
    }

    internal companion object {
        private const val TAG = "Contacts"
        private const val BATCH = 200
        private const val MAX_CONTACTS = 5_000
        private const val MAX_VALUES_PER_CONTACT = 4

        const val EXTRA_PRIMARY_NUMBER = "primaryNumber"
        const val EXTRA_HAS_CALL = "hasCall"

        val CONTACT_PROJECTION = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP,
            ContactsContract.Contacts.STARRED,
        )
    }
}

/** Up to two initials, for the monogram avatar. */
internal fun monogramFor(name: String): String {
    val tokens = name.trim().split(' ').filter { it.isNotBlank() }
    return when {
        tokens.isEmpty() -> "?"
        tokens.size == 1 -> tokens[0].take(1).uppercase()
        else -> (tokens.first().take(1) + tokens.last().take(1)).uppercase()
    }
}

internal fun Cursor.getLongOrZero(column: String): Long {
    val idx = getColumnIndex(column)
    return if (idx < 0 || isNull(idx)) 0L else getLong(idx)
}

internal fun Cursor.getStringOrNull(column: String): String? {
    val idx = getColumnIndex(column)
    return if (idx < 0 || isNull(idx)) null else getString(idx)
}
