package com.f3tch.core.common.text

import com.f3tch.core.model.QueryFilters
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SourceId
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns raw input into a [SearchQuery], peeling off `key:value` operators.
 *
 * Operators are stripped from the free-text portion, so typing `in:drive
 * invoice` searches Drive for "invoice" rather than for the literal string.
 * An unrecognised operator is left in the text — users type colons in
 * filenames and URLs, and silently dropping those would be worse than
 * ignoring an unknown prefix.
 */
@Singleton
class QueryParser(
    /**
     * Read per parse rather than captured, so changing the device time zone
     * takes effect without restarting the process.
     *
     * Public so that tests in other modules can pin it: `after:today` is
     * meaningless to assert on without a fixed zone.
     */
    private val zone: () -> ZoneId,
) {
    @Inject constructor() : this({ ZoneId.systemDefault() })


    fun parse(raw: String): SearchQuery {
        if (raw.isBlank()) return SearchQuery.Empty

        var categories = emptySet<ResultCategory>()
        var sources = emptySet<SourceId>()
        var from: String? = null
        var fileType: String? = null
        var after: Long? = null
        var before: Long? = null

        val freeText = StringBuilder()

        for (part in raw.split(' ')) {
            if (part.isEmpty()) continue
            val colon = part.indexOf(':')
            if (colon <= 0 || colon == part.lastIndex) {
                freeText.appendPart(part)
                continue
            }
            val key = part.substring(0, colon).lowercase()
            val value = part.substring(colon + 1)
            var consumed = true
            when (key) {
                "in", "is" -> {
                    val target = resolveScope(value)
                    if (target == null) {
                        consumed = false
                    } else {
                        categories = categories + target.first
                        target.second?.let { sources = sources + it }
                    }
                }
                "from", "to", "sender" -> from = TextNormalizer.normalize(value).ifEmpty { null }
                "type", "ext", "filetype" -> fileType = value.lowercase().removePrefix(".").ifEmpty { null }
                "after", "since" -> {
                    val parsed = parseDate(value)
                    if (parsed == null) consumed = false else after = parsed
                }
                "before", "until" -> {
                    val parsed = parseDate(value)
                    if (parsed == null) consumed = false else before = parsed
                }
                else -> consumed = false
            }
            if (!consumed) freeText.appendPart(part)
        }

        val text = freeText.toString().trim()
        return SearchQuery(
            raw = raw,
            normalized = TextNormalizer.normalize(text),
            tokens = TextNormalizer.tokenize(text),
            filters = QueryFilters(
                categories = categories,
                sources = sources,
                from = from,
                fileType = fileType,
                afterEpochMillis = after,
                beforeEpochMillis = before,
            ),
        )
    }

    private fun StringBuilder.appendPart(part: String) {
        if (isNotEmpty()) append(' ')
        append(part)
    }

    /** Maps an `in:` value onto a category and, when specific enough, a source. */
    private fun resolveScope(value: String): Pair<ResultCategory, SourceId?>? =
        when (value.lowercase()) {
            "app", "apps" -> ResultCategory.APPS to null
            "file", "files", "doc", "docs" -> ResultCategory.FILES to null
            "people", "contact", "contacts" -> ResultCategory.PEOPLE to SourceId.CONTACTS
            "call", "calls" -> ResultCategory.PEOPLE to SourceId.CALL_LOG
            "drive", "gdrive" -> ResultCategory.CLOUD to SourceId.GOOGLE_DRIVE
            "mail", "gmail", "email" -> ResultCategory.CLOUD to SourceId.GMAIL
            "cloud" -> ResultCategory.CLOUD to null
            "inapp", "in-app", "screen" -> ResultCategory.IN_APP to SourceId.IN_APP_CONTENT
            "action", "actions", "setting", "settings" -> ResultCategory.ACTIONS to null
            "web" -> ResultCategory.WEB to SourceId.WEB
            else -> null
        }

    /** Accepts `YYYY-MM-DD`, plus the relative forms people actually type. */
    private fun parseDate(value: String): Long? {
        val zoneId = zone()
        val today = LocalDate.now(zoneId)
        val date = when (value.lowercase()) {
            "today" -> today
            "yesterday" -> today.minusDays(1)
            "week" -> today.minusWeeks(1)
            "month" -> today.minusMonths(1)
            "year" -> today.minusYears(1)
            else -> try {
                LocalDate.parse(value)
            } catch (_: DateTimeParseException) {
                return null
            }
        }
        return date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }
}
