package com.f3tch.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.f3tch.core.database.F3tchDatabase
import com.f3tch.core.database.dao.ApiQuotaDao
import com.f3tch.core.database.dao.InAppAuditDao
import com.f3tch.core.database.dao.InteractionDao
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
            // Everything here is re-derivable bookkeeping, so a failed
            // migration should cost a re-index, not a crash loop.
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun sourceStateDao(db: F3tchDatabase): SourceStateDao = db.sourceStateDao()
    @Provides fun interactionDao(db: F3tchDatabase): InteractionDao = db.interactionDao()
    @Provides fun apiQuotaDao(db: F3tchDatabase): ApiQuotaDao = db.apiQuotaDao()
    @Provides fun inAppAuditDao(db: F3tchDatabase): InAppAuditDao = db.inAppAuditDao()
}
