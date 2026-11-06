package com.f3tch.core.index

import androidx.appsearch.app.GenericDocument
import com.f3tch.core.index.schema.F3tchSchema
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.model.SourceId
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln

/**
 * Converts between f3tch's domain [IndexDocument] and AppSearch's
 * [GenericDocument].
 *
 * The only interesting part is [documentScore]: AppSearch exposes a single
 * integer "document score" per document that it can rank by cheaply, without
 * reading any property. f3tch packs a *static* prior into it at write time —
 * source importance and content recency — so that even the plain
 * `RANKING_STRATEGY_DOCUMENT_SCORE` path produces a sensible order, and the
 * advanced ranking expression gets a useful term for free. Anything dynamic
 * (per-user usage, query-dependent signals) is applied later by
 * [com.f3tch.core.index.ranking.Scorer], because it changes without the
 * document changing.
 */
@Singleton
class DocumentMapper @Inject constructor(
    private val json: Json,
    private val time: TimeSource,
) {

    fun toGenericDocument(doc: IndexDocument): GenericDocument {
        val builder = GenericDocument.Builder<GenericDocument.Builder<*>>(
            /* namespace = */ IndexNamespaces.of(doc.sourceId),
            /* id = */ doc.id,
            /* schemaType = */ F3tchSchema.SCHEMA_TYPE,
        )
            .setPropertyString(F3tchSchema.TITLE, doc.title)
            .setPropertyString(F3tchSchema.SOURCE_ID, doc.sourceId.key)
            .setPropertyString(F3tchSchema.CATEGORY, doc.category.key)
            .setPropertyLong(F3tchSchema.TIMESTAMP, doc.timestamp)
            .setPropertyLong(F3tchSchema.SIZE_BYTES, doc.sizeBytes)
            .setPropertyLong(F3tchSchema.SENSITIVITY, doc.sensitivity.level.toLong())
            .setPropertyString(F3tchSchema.LAUNCH_JSON, json.encodeToString<LaunchAction>(doc.launch))
            .setPropertyString(F3tchSchema.ICON_JSON, json.encodeToString<IconRef>(doc.icon))
            .setScore(documentScore(doc))

        doc.subtitle?.let { builder.setPropertyString(F3tchSchema.SUBTITLE, it) }
        doc.body?.let { builder.setPropertyString(F3tchSchema.BODY, it) }
        doc.packageName?.let { builder.setPropertyString(F3tchSchema.PACKAGE_NAME, it) }
        doc.mimeType?.let { builder.setPropertyString(F3tchSchema.MIME_TYPE, it) }

        if (doc.keywords.isNotEmpty()) {
            builder.setPropertyString(F3tchSchema.KEYWORDS, *doc.keywords.toTypedArray())
        }
        // Email addresses live in their own RFC822-tokenised field.
        val emails = doc.extras[EXTRA_EMAILS]?.split(EMAIL_SEPARATOR)?.filter { it.isNotBlank() }
        if (!emails.isNullOrEmpty()) {
            builder.setPropertyString(F3tchSchema.EMAILS, *emails.toTypedArray())
        }
        if (doc.extras.isNotEmpty()) {
            builder.setPropertyString(F3tchSchema.EXTRAS_JSON, json.encodeToString(doc.extras))
        }
        if (doc.ttlMillis > 0L) {
            builder.setTtlMillis(doc.ttlMillis)
            // TTL is measured from the creation timestamp, so it has to be
            // "now" rather than the content's own timestamp — otherwise an
            // old email would expire the instant it was indexed.
            builder.setCreationTimestampMillis(time.nowMillis())
        }
        return builder.build()
    }

    fun fromGenericDocument(gd: GenericDocument): IndexDocument? {
        val sourceId = SourceId.fromKey(gd.getPropertyString(F3tchSchema.SOURCE_ID) ?: return null)
            ?: return null
        val category = ResultCategory.fromKey(gd.getPropertyString(F3tchSchema.CATEGORY) ?: "")
            ?: sourceId.category
        val launch = gd.getPropertyString(F3tchSchema.LAUNCH_JSON)
            ?.let { runCatching { json.decodeFromString<LaunchAction>(it) }.getOrNull() }
            ?: return null
        val icon = gd.getPropertyString(F3tchSchema.ICON_JSON)
            ?.let { runCatching { json.decodeFromString<IconRef>(it) }.getOrNull() }
            ?: IconRef.None
        val extras = gd.getPropertyString(F3tchSchema.EXTRAS_JSON)
            ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
            ?: emptyMap()

        return IndexDocument(
            id = gd.id,
            sourceId = sourceId,
            category = category,
            title = gd.getPropertyString(F3tchSchema.TITLE).orEmpty(),
            subtitle = gd.getPropertyString(F3tchSchema.SUBTITLE),
            body = gd.getPropertyString(F3tchSchema.BODY),
            keywords = gd.getPropertyStringArray(F3tchSchema.KEYWORDS)?.toList() ?: emptyList(),
            packageName = gd.getPropertyString(F3tchSchema.PACKAGE_NAME),
            mimeType = gd.getPropertyString(F3tchSchema.MIME_TYPE),
            timestamp = gd.getPropertyLong(F3tchSchema.TIMESTAMP),
            sizeBytes = gd.getPropertyLong(F3tchSchema.SIZE_BYTES),
            sensitivity = Sensitivity.fromLevel(gd.getPropertyLong(F3tchSchema.SENSITIVITY).toInt()),
            launch = launch,
            icon = icon,
            ttlMillis = gd.ttlMillis,
            extras = extras,
        )
    }

    /**
     * Static prior in `[0, 1000]`.
     *
     * Two terms: the source/category weight, and a logarithmic recency decay
     * with a ~30 day half-life. Log rather than linear because the difference
     * between "today" and "last week" matters far more than between "last
     * year" and "two years ago", and a linear decay flattens exactly where
     * users still care.
     */
    internal fun documentScore(doc: IndexDocument): Int {
        val categoryTerm = (doc.category.defaultWeight / MAX_CATEGORY_WEIGHT).coerceIn(0f, 1f)
        val recencyTerm = recency(doc.timestamp)
        val blended = 0.6f * categoryTerm + 0.4f * recencyTerm
        return (blended * 1000f).toInt().coerceIn(0, 1000)
    }

    private fun recency(timestamp: Long): Float {
        if (timestamp <= 0L) return 0.35f // unknown: neither fresh nor stale
        val ageMillis = (time.nowMillis() - timestamp).coerceAtLeast(0L)
        val ageDays = ageMillis.toDouble() / 86_400_000.0
        // 1 / (1 + ln(1 + days/30)) -> 1.0 today, ~0.59 at 30d, ~0.42 at 180d.
        return (1.0 / (1.0 + ln(1.0 + ageDays / 30.0))).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        /** Extras key holding `\u001F`-separated email addresses. */
        const val EXTRA_EMAILS = "emails"
        const val EMAIL_SEPARATOR = "\u001F"
        private const val MAX_CATEGORY_WEIGHT = 1.30f
    }
}
