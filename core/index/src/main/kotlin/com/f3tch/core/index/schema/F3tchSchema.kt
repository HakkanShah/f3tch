package com.f3tch.core.index.schema

import androidx.appsearch.app.AppSearchSchema
import androidx.appsearch.app.AppSearchSchema.LongPropertyConfig
import androidx.appsearch.app.AppSearchSchema.PropertyConfig
import androidx.appsearch.app.AppSearchSchema.StringPropertyConfig

/**
 * The AppSearch schema f3tch indexes everything into.
 *
 * ## Why one document type instead of `@Document` classes per source
 *
 * AppSearch ships an annotation processor that generates converters from
 * `@Document`-annotated classes. f3tch deliberately does not use it:
 *
 *  * It is a javac annotation processor, so it would force `kapt` into a
 *    build that is otherwise pure KSP — a whole extra stub-generation pass on
 *    every module that touches the index.
 *  * A universal indexer wants *one* `SearchSpec` to span every source. With
 *    one type per source, every query either enumerates schema types or loses
 *    the ability to rank across them coherently.
 *  * The ranking-relevant knobs here (per-property tokenizers, prefix vs exact
 *    indexing, `RANGE`-indexed longs for date filters) are exactly what the
 *    annotations abstract away, and they are the whole game for result quality.
 *
 * The cost is a hand-written mapping layer ([com.f3tch.core.index.DocumentMapper]),
 * which is a fair trade for a fixed, well-understood shape.
 *
 * ## Property design
 *
 * [TITLE], [SUBTITLE], [BODY] and [KEYWORDS] are prefix-indexed with the plain
 * tokenizer so a partial last word still matches — a search box that only
 * matches whole words feels broken. Everything used purely for filtering
 * ([SOURCE_ID], [CATEGORY], [PACKAGE_NAME], [MIME_TYPE]) is `VERBATIM` +
 * `INDEXING_TYPE_EXACT_TERMS`, which is both cheaper to index and avoids a
 * package name's dots being tokenised into noise.
 *
 * ## Versioning
 *
 * [VERSION] must be incremented on any change below. AppSearch migrates by
 * either running a `Migrator` or dropping incompatible documents; f3tch takes
 * the simple route and forces a full re-index, which is safe because every
 * document is re-derivable from its source.
 */
object F3tchSchema {

    const val SCHEMA_TYPE = "F3tchDoc"

    /** Bump on every schema change. See the class doc. */
    const val VERSION = 1

    // --- Display / match properties -----------------------------------------
    const val TITLE = "title"
    const val SUBTITLE = "subtitle"
    const val BODY = "body"
    const val KEYWORDS = "keywords"

    /**
     * Email addresses, tokenised with RFC822 so that indexing
     * "Ada Lovelace <ada@example.com>" makes *all* of "ada", "lovelace",
     * "example.com" and the full address matchable. Plain tokenisation would
     * shred the address into useless fragments. Feature-gated at write time:
     * see [com.f3tch.core.index.AppSearchIndex].
     */
    const val EMAILS = "emails"

    // --- Filter properties ---------------------------------------------------
    const val SOURCE_ID = "sourceId"
    const val CATEGORY = "category"
    const val PACKAGE_NAME = "packageName"
    const val MIME_TYPE = "mimeType"

    // --- Ranking / metadata --------------------------------------------------
    const val TIMESTAMP = "timestamp"
    const val SIZE_BYTES = "sizeBytes"
    const val SENSITIVITY = "sensitivity"
    const val USAGE_COUNT = "usageCount"
    const val LAST_USED_AT = "lastUsedAt"

    // --- Opaque payload ------------------------------------------------------
    const val LAUNCH_JSON = "launchJson"
    const val ICON_JSON = "iconJson"
    const val EXTRAS_JSON = "extrasJson"

    /**
     * Full-text, prefix-matched, tokenised normally. Per-field weighting is not
     * a schema concept in AppSearch; it is applied at query time via
     * `SearchSpec.setPropertyWeights`.
     */
    private fun searchableString(name: String): StringPropertyConfig =
        StringPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
            .build()

    /** RFC822-tokenised repeated string, for email address fields. */
    private fun emailString(name: String): StringPropertyConfig =
        StringPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_REPEATED)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_RFC822)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
            .build()

    private fun searchableRepeatedString(name: String): StringPropertyConfig =
        StringPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_REPEATED)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_PREFIXES)
            .build()

    /** Exact-match only: enum keys, package names, mime types. */
    private fun exactString(name: String): StringPropertyConfig =
        StringPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_VERBATIM)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_EXACT_TERMS)
            .build()

    /** Not indexed at all: payloads we only ever read back. */
    private fun opaqueString(name: String): StringPropertyConfig =
        StringPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
            .setTokenizerType(StringPropertyConfig.TOKENIZER_TYPE_NONE)
            .setIndexingType(StringPropertyConfig.INDEXING_TYPE_NONE)
            .build()

    /** Range-indexed so `after:`/`before:` filters push down into the query. */
    private fun rangeLong(name: String): LongPropertyConfig =
        LongPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
            .setIndexingType(LongPropertyConfig.INDEXING_TYPE_RANGE)
            .build()

    private fun plainLong(name: String): LongPropertyConfig =
        LongPropertyConfig.Builder(name)
            .setCardinality(PropertyConfig.CARDINALITY_OPTIONAL)
            .setIndexingType(LongPropertyConfig.INDEXING_TYPE_NONE)
            .build()

    /**
     * Set once, before [schema] is first touched, from
     * `session.features.isFeatureSupported(Features.TOKENIZER_TYPE_RFC822)`.
     * On a platform that lacks RFC822 the email field degrades to plain
     * tokenisation rather than failing `setSchema`.
     */
    @Volatile
    var rfc822Supported: Boolean = true

    val schema: AppSearchSchema by lazy {
        AppSearchSchema.Builder(SCHEMA_TYPE)
            .addProperty(searchableString(TITLE))
            .addProperty(searchableString(SUBTITLE))
            .addProperty(searchableString(BODY))
            .addProperty(searchableRepeatedString(KEYWORDS))
            .addProperty(if (rfc822Supported) emailString(EMAILS) else searchableRepeatedString(EMAILS))
            .addProperty(exactString(SOURCE_ID))
            .addProperty(exactString(CATEGORY))
            .addProperty(exactString(PACKAGE_NAME))
            .addProperty(exactString(MIME_TYPE))
            .addProperty(rangeLong(TIMESTAMP))
            .addProperty(plainLong(SIZE_BYTES))
            .addProperty(plainLong(SENSITIVITY))
            .addProperty(plainLong(USAGE_COUNT))
            .addProperty(rangeLong(LAST_USED_AT))
            .addProperty(opaqueString(LAUNCH_JSON))
            .addProperty(opaqueString(ICON_JSON))
            .addProperty(opaqueString(EXTRAS_JSON))
            .build()
    }
}
