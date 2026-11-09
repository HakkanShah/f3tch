package com.f3tch.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.f3tch.core.database.F3tchDatabase
import com.f3tch.core.database.dao.ApiQuotaDao
import com.f3tch.core.database.dao.InAppAuditDao
import androidx.sqlite.execSQL
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.database.dao.SearchHistoryDao
import com.f3tch.core.database.dao.SourceStateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): F3tchDatabase =
        Room.databaseBuilder(context, F3tchDatabase::class.java, F3tchDatabase.NAME)
            // WAL: the sync workers write while the overlay reads. Truncate
            // journalling would make those contend.
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_1_2)
            // Still the last resort, for a schema this has no path from.
            // Everything here is re-derivable bookkeeping, so a failed
            // migration should cost a re-index, not a crash loop — but a
            // real migration is written wherever one is cheap, because
            // dropping the interaction table silently resets the most-used
            // row the user has spent weeks teaching.
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun searchHistoryDao(db: F3tchDatabase): SearchHistoryDao = db.searchHistoryDao()
    @Provides fun sourceStateDao(db: F3tchDatabase): SourceStateDao = db.sourceStateDao()
    @Provides fun interactionDao(db: F3tchDatabase): InteractionDao = db.interactionDao()
    @Provides fun apiQuotaDao(db: F3tchDatabase): ApiQuotaDao = db.apiQuotaDao()
    @Provides fun inAppAuditDao(db: F3tchDatabase): InAppAuditDao = db.inAppAuditDao()
}

/**
 * Adds `search_history` for the History tab.
 *
 * A hand-written migration rather than a destructive fallback: the only new
 * thing is one table, and falling back would drop `interaction` with it —
 * which is what the most-used row is built from, so every user would silently
 * lose weeks of learned ranking to gain a feature.
 *
 * Column types and the NOT NULL constraints must match what Room generates
 * for SearchHistoryEntity exactly, or validation fails on first open.
 */
internal val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `search_history` (
                `normalized` TEXT NOT NULL,
                `raw` TEXT NOT NULL,
                `lastRunAtMillis` INTEGER NOT NULL,
                `runCount` INTEGER NOT NULL,
                `resultCount` INTEGER NOT NULL,
                PRIMARY KEY(`normalized`)
            )
            """.trimIndent(),
        )
    }
}
