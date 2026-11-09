package com.f3tch.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A search the user actually ran.
 *
 * ### What counts as "ran"
 *
 * Not every keystroke. A query is recorded when the user acts on it — opens
 * a result or submits it to the web — because recording as they type would
 * fill the list with every prefix of every word ("i", "in", "inv", "invo")
 * and bury the handful of searches they meant.
 *
 * Keyed on the normalised query so searching the same thing twice updates one
 * row rather than growing the table, which also means the list is of distinct
 * things looked for rather than a log of attempts.
 */
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val normalized: String,
    /** As typed, for display. The key is normalised; this is not. */
    val raw: String,
    val lastRunAtMillis: Long,
    val runCount: Int = 1,
    /** How many results it found, so a fruitless search can be told apart. */
    val resultCount: Int = 0,
)
