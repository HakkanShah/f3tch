package com.f3tch.sources.di

import com.f3tch.sources.SearchSource
import com.f3tch.sources.accessibility.InAppContentSource
import com.f3tch.sources.actions.SystemActionsSource
import com.f3tch.sources.apps.AppShortcutsSource
import com.f3tch.sources.apps.InstalledAppsSource
import com.f3tch.sources.cloud.DriveSource
import com.f3tch.sources.cloud.GmailSource
import com.f3tch.sources.files.DeviceFilesSource
import com.f3tch.sources.files.IndexedFoldersSource
import com.f3tch.sources.people.CallLogSource
import com.f3tch.sources.people.ContactsSource
import com.f3tch.sources.web.WebSearchSource
import com.f3tch.sources.web.WebSuggestSource
import dagger.Binds
import dagger.Module
import dagger.multibindings.IntoSet
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds every source into the set [com.f3tch.sources.SourceRegistry] consumes.
 *
 * Multibinding rather than a hand-written list so that adding a source is one
 * line here and nothing anywhere else — the registry, the sync scheduler, the
 * settings screen and the search pipeline all pick it up automatically.
 */
@Module
@InstallIn(SingletonComponent::class)
interface SourcesModule {

    @Binds @IntoSet fun installedApps(impl: InstalledAppsSource): SearchSource

    @Binds @IntoSet fun appShortcuts(impl: AppShortcutsSource): SearchSource

    @Binds @IntoSet fun systemActions(impl: SystemActionsSource): SearchSource

    @Binds @IntoSet fun deviceFiles(impl: DeviceFilesSource): SearchSource

    @Binds @IntoSet fun indexedFolders(impl: IndexedFoldersSource): SearchSource

    @Binds @IntoSet fun contacts(impl: ContactsSource): SearchSource

    @Binds @IntoSet fun callLog(impl: CallLogSource): SearchSource

    @Binds @IntoSet fun inAppContent(impl: InAppContentSource): SearchSource

    @Binds @IntoSet fun drive(impl: DriveSource): SearchSource

    @Binds @IntoSet fun gmail(impl: GmailSource): SearchSource

    @Binds @IntoSet fun webSearch(impl: WebSearchSource): SearchSource

    @Binds @IntoSet fun webSuggest(impl: WebSuggestSource): SearchSource
}
