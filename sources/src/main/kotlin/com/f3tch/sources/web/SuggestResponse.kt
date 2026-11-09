package com.f3tch.sources.web

/**
 * Parser for the OpenSearch suggestions payload every engine answers with:
 *
 * ```
 * ["typed", ["first", "second", ...], ...anything else...]
 * ```
 *
 * ### Why this is hand-written rather than `org.json`
 *
 * Two reasons, and the second is the one that matters.
 *
 * `org.json` ships in `android.jar` only as a stub that throws "not mocked"
 * under plain JVM unit tests, so a parser built on it can only be tested
 * under Robolectric — which is a heavy price for reading a list of strings,
 * and it means the cheapest possible test of the riskiest code is the one
 * that is awkward to run.
 *
 * And the input is hostile by definition: it is whatever a third party
 * returned, including an HTML error page, a truncated body or a rate-limit
 * JSON object. A scanner that only ever looks for the second top-level array
 * and takes the strings out of it cannot be surprised by the rest, and the
 * engines disagree about the rest — Google appends description and metadata
 * arrays that DuckDuckGo does not send at all.
 */
internal object SuggestResponse {

    fun parse(body: String, max: Int): List<String> {
        if (body.isEmpty() || body.first() != '[') return emptyList()

        var i = 1
        var arraysSeen = 0
        val out = ArrayList<String>(max)

        while (i < body.length) {
            when (body[i]) {
                '"' -> i = skipString(body, i)
                '[' -> {
                    arraysSeen++
                    // The first nested array is the suggestions. Anything
                    // after it belongs to whichever engine sent it.
                    if (arraysSeen == 1) {
                        i = readStrings(body, i + 1, max, out)
                        return out
                    }
                    i = skipBalanced(body, i, '[', ']')
                }
                '{' -> i = skipBalanced(body, i, '{', '}')
                else -> i++
            }
        }
        return out
    }

    /** Reads string elements until the array closes or [max] is reached. */
    private fun readStrings(body: String, from: Int, max: Int, out: MutableList<String>): Int {
        var i = from
        while (i < body.length) {
            when (body[i]) {
                ']' -> return i + 1
                '"' -> {
                    val end = skipString(body, i)
                    if (out.size < max) {
                        unescape(body.substring(i + 1, end - 1))
                            .takeIf { it.isNotBlank() }
                            ?.let(out::add)
                    }
                    i = end
                }
                // A nested array or object inside the suggestions list is not
                // a suggestion; skip it rather than giving up on the rest.
                '[' -> i = skipBalanced(body, i, '[', ']')
                '{' -> i = skipBalanced(body, i, '{', '}')
                else -> i++
            }
        }
        return i
    }

    /** From an opening quote to one past the closing quote. */
    private fun skipString(body: String, from: Int): Int {
        var i = from + 1
        while (i < body.length) {
            when (body[i]) {
                '\\' -> i += 2
                '"' -> return i + 1
                else -> i++
            }
        }
        return i
    }

    private fun skipBalanced(body: String, from: Int, open: Char, close: Char): Int {
        var depth = 0
        var i = from
        while (i < body.length) {
            when (body[i]) {
                '"' -> { i = skipString(body, i); continue }
                open -> depth++
                close -> { depth--; if (depth == 0) return i + 1 }
            }
            i++
        }
        return i
    }

    private fun unescape(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\' || i == raw.lastIndex) { sb.append(c); i++; continue }
            when (val e = raw[i + 1]) {
                'n' -> { sb.append('\n'); i += 2 }
                't' -> { sb.append('\t'); i += 2 }
                'u' -> {
                    val hex = raw.substring(i + 2, minOf(i + 6, raw.length))
                    hex.toIntOrNull(16)?.let { sb.append(it.toChar()); i += 6 }
                        ?: run { sb.append(e); i += 2 }
                }
                else -> { sb.append(e); i += 2 }
            }
        }
        return sb.toString()
    }
}
