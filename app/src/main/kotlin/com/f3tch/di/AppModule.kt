package com.f3tch.di

import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.sources.apps.AppIndexRefreshScheduler
import com.f3tch.sync.SyncScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-level wiring, for the one dependency that cannot live lower down.
 *
 * `:sources` declares [AppIndexRefreshScheduler] but must not depend on
 * `:sync` (which depends on `:sources`) or on the UI layer that owns the icon
 * cache. `:app` sits above both, so the implementation belongs here — this is
 * the module graph doing its job rather than a workaround.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun appIndexRefreshScheduler(impl: WorkManagerAppRefreshScheduler): AppIndexRefreshScheduler = impl
}

@Singleton
class WorkManagerAppRefreshScheduler @Inject constructor(
    private val syncScheduler: SyncScheduler,
    private val iconLoader: AppIconLoader,
) : AppIndexRefreshScheduler {

    override fun requestAppIndexRefresh(changedPackage: String?) {
        // Dropping the icon first means that if the refresh is coalesced away,
        // a reinstalled app still stops showing its old icon.
        iconLoader.invalidate(changedPackage)
        syncScheduler.refreshApps()
    }
}
