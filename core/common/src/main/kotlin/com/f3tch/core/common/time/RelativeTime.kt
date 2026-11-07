package com.f3tch.core.common.time

import java.util.concurrent.TimeUnit

/**
 * Short, glanceable ages for zero-state rows: "2h ago", "Yesterday".
 *
 * Deliberately coarse. The zero state is read in under a second, and the
 * difference between 14 and 17 minutes changes nothing the user will do, so
 * spending their attention on that precision is a bad trade. Buckets are
 * chosen so the string never exceeds "Yesterday" in width and so it never
 * needs to reflow the row it sits in.
 *
 * Not `DateUtils.getRelativeTimeSpanString`: that allocates a `Formatter` and
 * a `StringBuilder` per call and is documented as unsuitable for list items,
 * and this runs for every row each time the overlay opens.
 */
object RelativeTime {

    fun shortAgo(thenMillis: Long, nowMillis: Long): String? {
        if (thenMillis <= 0L) return null
        val delta = nowMillis - thenMillis
        // A clock that moved backwards, or a timestamp from the future. Saying
        // nothing beats saying "-3h ago".
        if (delta < 0L) return null

        val minutes = TimeUnit.MILLISECONDS.toMinutes(delta)
        if (minutes < 1L) return "just now"
        if (minutes < 60L) return "${minutes}m ago"

        val hours = TimeUnit.MILLISECONDS.toHours(delta)
        if (hours < 24L) return "${hours}h ago"

        val days = TimeUnit.MILLISECONDS.toDays(delta)
        if (days == 1L) return "Yesterday"
        if (days < 7L) return "${days}d ago"

        val weeks = days / 7L
        if (weeks < 5L) return "${weeks}w ago"
        return "a while ago"
    }
}
