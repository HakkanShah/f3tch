package com.f3tch.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Per-source sync bookkeeping: the delta cursor, counts, and last outcome.
 *
 * The cursor is the single most important field here. Drive hands out a
 * `changes.list` page token, Gmail a `historyId`, MediaStore a generation
 * number and the contacts provider a timestamp — all of them opaque to f3tch,
 * all of them the difference between a cheap delta sync and re-downloading
 * everything on every pass.
 */
@Entity(tableName = "source_state")
data class SourceStateEntity(
    @PrimaryKey val sourceKey: String,
    val cursor: String? = null,
    val lastSyncAtMillis: Long = 0L,
    val lastSuccessAtMillis: Long = 0L,
    val documentCount: Int = 0,
    val lastOutcome: String? = null,
    val lastMessage: String? = null,
    /** Consecutive failures, for backoff and for the circuit breaker. */
    val consecutiveFailures: Int = 0,
    /** Do not attempt again before this instant (server-advised). */
    val retryNotBeforeMillis: Long = 0L,
)

/**
 * What the user actually opens, keyed by `sourceKey:documentId`.
 *
 * This is f3tch's only behavioural signal, and it is deliberately small:
 * counts and timestamps, never the query text that led to the open. Storing
 * queries would turn the ranking table into a searchable history of everything
 * the user has ever looked for, which is not a trade worth making for a
 * marginally better score.
 */
@Entity(
    tableName = "interaction",
    indices = [Index(value = ["lastOpenedAtMillis"])],
)
data class InteractionEntity(
    @PrimaryKey val resultKey: String,
    val sourceKey: String,
    val openCount: Int = 0,
    val lastOpenedAtMillis: Long = 0L,
    val impressionsWithoutOpen: Int = 0,
)

/**
 * Daily API budget per host.
 *
 * Google's quotas are per-project, not per-device, so a shipped app has to
 * self-limit or a minority of heavy users will exhaust the project quota for
 * everyone. [used] is reset when [windowStartMillis] rolls over to a new day.
 */
@Entity(tableName = "api_quota")
data class ApiQuotaEntity(
    @PrimaryKey val host: String,
    val windowStartMillis: Long,
    val used: Int,
    val limit: Int,
)

/**
 * Transparency log for accessibility-based in-app indexing.
 *
 * Every pass the service makes writes a row here, and the privacy dashboard
 * shows it verbatim. An opaque "trust us, it's on-device" claim is not good
 * enough for a feature that reads other apps' screens; this is how the user
 * can see exactly which apps were read, when, how much was kept and how much
 * was dropped as sensitive.
 */
@Entity(
    tableName = "in_app_audit",
    indices = [Index(value = ["atMillis"]), Index(value = ["packageName"])],
)
data class InAppAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val atMillis: Long,
    val nodesVisited: Int,
    val documentsIndexed: Int,
    /** Fields skipped because they were password/sensitive/too short. */
    val fieldsRedacted: Int,
)
