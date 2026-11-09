package com.f3tch.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.f3tch.core.database.entity.ApiQuotaEntity
import com.f3tch.core.database.entity.InAppAuditEntity
import com.f3tch.core.database.entity.InteractionEntity
import com.f3tch.core.database.entity.SearchHistoryEntity
import com.f3tch.core.database.entity.SourceStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceStateDao {

    @Query("SELECT * FROM source_state")
    fun observeAll(): Flow<List<SourceStateEntity>>

    @Query("SELECT * FROM source_state WHERE sourceKey = :sourceKey")
    suspend fun get(sourceKey: String): SourceStateEntity?

    @Upsert
    suspend fun upsert(state: SourceStateEntity)

    @Query("UPDATE source_state SET cursor = :cursor WHERE sourceKey = :sourceKey")
    suspend fun updateCursor(sourceKey: String, cursor: String?)

    @Query("DELETE FROM source_state WHERE sourceKey = :sourceKey")
    suspend fun delete(sourceKey: String)

    @Query("DELETE FROM source_state")
    suspend fun clear()
}

@Dao
interface InteractionDao {

    @Query("SELECT * FROM interaction WHERE resultKey IN (:keys)")
    suspend fun forKeys(keys: List<String>): List<InteractionEntity>

    /**
     * The zero-state list: what the user reaches for most, decayed by recency.
     *
     * Done in SQL rather than in Kotlin because it runs on every overlay open
     * and the alternative is loading the whole table to sort it.
     */
    @Query(
        """
        SELECT * FROM interaction
        ORDER BY (openCount * 1.0) / (1.0 + ((:nowMillis - lastOpenedAtMillis) / 86400000.0)) DESC
        LIMIT :limit
        """,
    )
    suspend fun topByFrecency(nowMillis: Long, limit: Int): List<InteractionEntity>

    /**
     * Pure frequency, for the "Most used" tiles.
     *
     * Deliberately *not* frecency. The tile row is meant to be muscle memory:
     * the same handful of apps in the same places every time the overlay
     * opens. Decaying by recency would reshuffle it through the day and turn a
     * row you can hit without looking into one you have to read.
     *
     * A floor on openCount keeps a single accidental tap out of the row.
     */
    @Query(
        """
        SELECT * FROM interaction
        WHERE openCount >= :minOpens
        ORDER BY openCount DESC, lastOpenedAtMillis DESC
        LIMIT :limit
        """,
    )
    suspend fun topByOpenCount(minOpens: Int, limit: Int): List<InteractionEntity>

    /** Straight recency, for "Recent". Frecency would bury this morning's one-off. */
    @Query("SELECT * FROM interaction ORDER BY lastOpenedAtMillis DESC LIMIT :limit")
    suspend fun mostRecent(limit: Int): List<InteractionEntity>

    /**
     * Records an open. Written as an upsert-then-increment pair inside one
     * transaction so two quick taps cannot lose a count to a read-modify-write
     * race.
     */
    @Transaction
    suspend fun recordOpen(resultKey: String, sourceKey: String, atMillis: Long) {
        insertIgnore(InteractionEntity(resultKey = resultKey, sourceKey = sourceKey))
        increment(resultKey, atMillis)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: InteractionEntity)

    @Query(
        """
        UPDATE interaction
        SET openCount = openCount + 1,
            lastOpenedAtMillis = :atMillis,
            impressionsWithoutOpen = 0
        WHERE resultKey = :resultKey
        """,
    )
    suspend fun increment(resultKey: String, atMillis: Long)

    /** Forgets one row, so it leaves the recents list. */
    @Query("DELETE FROM interaction WHERE resultKey = :resultKey")
    suspend fun deleteByKey(resultKey: String)

    @Query("DELETE FROM interaction WHERE sourceKey = :sourceKey")
    suspend fun deleteForSource(sourceKey: String)

    @Query("DELETE FROM interaction")
    suspend fun clear()

    /**
     * Drops rows for results that have not been opened in a long time, so the
     * table cannot grow without bound on a device used for years.
     */
    @Query("DELETE FROM interaction WHERE lastOpenedAtMillis < :beforeMillis")
    suspend fun pruneOlderThan(beforeMillis: Long)
}

@Dao
interface SearchHistoryDao {

    @Query("SELECT * FROM search_history ORDER BY lastRunAtMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SearchHistoryEntity>>

    @Query("SELECT * FROM search_history ORDER BY runCount DESC, lastRunAtMillis DESC LIMIT :limit")
    suspend fun topRepeated(limit: Int): List<SearchHistoryEntity>

    /**
     * Records a run, incrementing rather than inserting a duplicate.
     *
     * Upsert-then-increment inside one transaction, like [InteractionDao],
     * so two fast submissions of the same query cannot lose a count to a
     * read-modify-write race.
     */
    @Transaction
    suspend fun record(normalized: String, raw: String, atMillis: Long, resultCount: Int) {
        if (normalized.isBlank()) return
        insertIgnore(
            SearchHistoryEntity(
                normalized = normalized,
                raw = raw,
                lastRunAtMillis = atMillis,
                resultCount = resultCount,
            ),
        )
        touch(normalized, raw, atMillis, resultCount)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: SearchHistoryEntity)

    @Query(
        """
        UPDATE search_history
        SET runCount = runCount + 1,
            lastRunAtMillis = :atMillis,
            raw = :raw,
            resultCount = :resultCount
        WHERE normalized = :normalized
        """,
    )
    suspend fun touch(normalized: String, raw: String, atMillis: Long, resultCount: Int)

    @Query("DELETE FROM search_history WHERE normalized = :normalized")
    suspend fun delete(normalized: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()

    /** Keeps the table bounded on a phone used for years. */
    @Query(
        """
        DELETE FROM search_history WHERE normalized NOT IN (
            SELECT normalized FROM search_history ORDER BY lastRunAtMillis DESC LIMIT :keep
        )
        """,
    )
    suspend fun prune(keep: Int)
}

@Dao
interface ApiQuotaDao {

    @Query("SELECT * FROM api_quota WHERE host = :host")
    suspend fun get(host: String): ApiQuotaEntity?

    @Upsert
    suspend fun upsert(quota: ApiQuotaEntity)

    /**
     * Consumes [amount] from [host]'s budget if it is available, resetting the
     * window first when the day has rolled over.
     *
     * @return true when the call may proceed.
     */
    @Transaction
    suspend fun tryConsume(host: String, windowStartMillis: Long, limit: Int, amount: Int): Boolean {
        val current = get(host)
        val row = when {
            current == null -> ApiQuotaEntity(host, windowStartMillis, 0, limit)
            current.windowStartMillis != windowStartMillis ->
                ApiQuotaEntity(host, windowStartMillis, 0, limit)
            else -> current
        }
        if (row.used + amount > limit) {
            upsert(row)
            return false
        }
        upsert(row.copy(used = row.used + amount, limit = limit))
        return true
    }

    @Query("DELETE FROM api_quota")
    suspend fun clear()
}

@Dao
interface InAppAuditDao {

    @Query("SELECT * FROM in_app_audit ORDER BY atMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<InAppAuditEntity>>

    @Insert
    suspend fun insert(entry: InAppAuditEntity)

    @Query("SELECT COUNT(*) FROM in_app_audit WHERE packageName = :packageName")
    suspend fun countFor(packageName: String): Int

    @Query("DELETE FROM in_app_audit WHERE atMillis < :beforeMillis")
    suspend fun pruneOlderThan(beforeMillis: Long)

    @Query("DELETE FROM in_app_audit")
    suspend fun clear()
}
