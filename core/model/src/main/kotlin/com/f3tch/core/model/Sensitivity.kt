package com.f3tch.core.model

/**
 * How carefully a document must be handled once indexed.
 *
 * Drives three things: whether a snippet may be rendered in the overlay (which
 * can be visible over another app, and in screenshots), how long the document
 * may live in the index, and whether it is included in "clear my data" sweeps
 * by default.
 */
enum class Sensitivity(val level: Int) {
    /** Public or trivially re-derivable: app names, settings actions. */
    PUBLIC(0),

    /** Personal but low-risk: file names, contact names. */
    PERSONAL(1),

    /** Personal content: email subjects, in-app text, call history. */
    CONFIDENTIAL(2),
    ;

    /** Snippets are suppressed in the overlay above this level. */
    val snippetAllowed: Boolean get() = level < CONFIDENTIAL.level

    companion object {
        fun fromLevel(level: Int): Sensitivity =
            entries.firstOrNull { it.level == level } ?: CONFIDENTIAL
    }
}
