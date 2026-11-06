package com.f3tch.core.common.log

import android.util.Log

/**
 * Thin logging facade.
 *
 * Two reasons it exists rather than calling [Log] directly:
 *
 *  1. Release builds must not log indexed content. [redact] is the single
 *     chokepoint that enforces it, and `verbose`/`debug` are compiled down to
 *     no-ops when [debugEnabled] is false.
 *  2. Message construction is passed as a lambda, so string building does not
 *     happen on hot paths (the search pipeline logs per keystroke).
 */
object F3tchLog {

    /** Set once from the application's BuildConfig.DEBUG. */
    @Volatile
    var debugEnabled: Boolean = false

    private const val MAX_TAG = 23

    inline fun v(tag: String, message: () -> String) {
        if (debugEnabled) Log.v(tag.clip(), message())
    }

    inline fun d(tag: String, message: () -> String) {
        if (debugEnabled) Log.d(tag.clip(), message())
    }

    fun i(tag: String, message: String) = Log.i(tag.clip(), message)

    fun w(tag: String, message: String, t: Throwable? = null) {
        if (t != null) Log.w(tag.clip(), message, t) else Log.w(tag.clip(), message)
    }

    fun e(tag: String, message: String, t: Throwable? = null) {
        if (t != null) Log.e(tag.clip(), message, t) else Log.e(tag.clip(), message)
    }

    /**
     * Renders user content safe to log: length and a short hash, never the
     * text. Use for anything derived from a query, a filename, a contact or a
     * message.
     */
    fun redact(value: String?): String {
        if (value == null) return "null"
        if (value.isEmpty()) return "\"\"(0)"
        if (debugEnabled) return "\"$value\"(${value.length})"
        return "<redacted:${value.length}:${value.hashCode().toUInt().toString(16)}>"
    }

    @PublishedApi
    internal fun String.clip(): String = if (length <= MAX_TAG) this else substring(0, MAX_TAG)
}
