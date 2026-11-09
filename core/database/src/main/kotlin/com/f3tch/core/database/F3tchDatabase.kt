package com.f3tch.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.f3tch.core.database.dao.ApiQuotaDao
import com.f3tch.core.database.dao.InAppAuditDao
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.database.dao.SearchHistoryDao
import com.f3tch.core.database.dao.SourceStateDao
import com.f3tch.core.database.entity.ApiQuotaEntity
import com.f3tch.core.database.entity.InAppAuditEntity
import com.f3tch.core.database.entity.InteractionEntity
import com.f3tch.core.database.entity.SearchHistoryEntity
import com.f3tch.core.database.entity.SourceStateEntity

/**
 * f3tch's relational store.
 *
 * Note what is *not* here: no indexed content. Document text lives only in
 * AppSearch, which gives exactly one place to wipe when the user revokes a
 * source. This database holds only bookkeeping — cursors, counts, budgets and
 * the audit trail — so it stays small enough to be fast without tuning.
 */
@Database(
    entities = [
        SourceStateEntity::class,
        InteractionEntity::class,
        ApiQuotaEntity::class,
        InAppAuditEntity::class,
        SearchHistoryEntity::class,
    ],
    // 2: adds search_history, for the History tab.
    version = 2,
    exportSchema = true,
)
abstract class F3tchDatabase : RoomDatabase() {
    abstract fun sourceStateDao(): SourceStateDao
    abstract fun interactionDao(): InteractionDao
    abstract fun apiQuotaDao(): ApiQuotaDao
    abstract fun inAppAuditDao(): InAppAuditDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        const val NAME = "f3tch.db"
    }
}
