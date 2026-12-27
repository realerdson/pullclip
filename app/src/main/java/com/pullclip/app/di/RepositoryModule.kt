package com.pullclip.app.di

import com.pullclip.app.data.api.SmartLinkResolver
import com.pullclip.app.data.extract.YtDlpExtractor
import com.pullclip.app.data.worker.ExtractorPageFileLinks
import com.pullclip.app.data.worker.PageFileLinks
import com.pullclip.app.domain.repository.MediaExtractor
import com.pullclip.app.data.clipboard.AndroidClipboardRepository
import com.pullclip.app.data.repository.DownloadRepositoryImpl
import com.pullclip.app.data.settings.PrefsDownloadPreferences
import com.pullclip.app.data.update.GitHubAppUpdates
import com.pullclip.app.domain.repository.AppUpdates
import com.pullclip.app.data.storage.AndroidStorageSpace
import com.pullclip.app.domain.repository.DownloadPreferences
import com.pullclip.app.domain.repository.ClipboardRepository
import com.pullclip.app.domain.repository.DownloadRepository
import com.pullclip.app.domain.repository.LinkResolver
import com.pullclip.app.domain.repository.StorageSpace
import com.pullclip.app.data.settings.PrefsAppearancePreferences
import com.pullclip.app.domain.repository.AppearancePreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository
    @Binds abstract fun bindClipboardRepository(impl: AndroidClipboardRepository): ClipboardRepository
    @Binds abstract fun bindLinkResolver(impl: SmartLinkResolver): LinkResolver
    @Binds abstract fun bindMediaExtractor(impl: YtDlpExtractor): MediaExtractor
    @Binds abstract fun bindPageFileLinks(impl: ExtractorPageFileLinks): PageFileLinks
    @Binds abstract fun bindStorageSpace(impl: AndroidStorageSpace): StorageSpace
    @Binds abstract fun bindDownloadPreferences(impl: PrefsDownloadPreferences): DownloadPreferences
    @Binds abstract fun bindAppUpdates(impl: GitHubAppUpdates): AppUpdates
    @Binds abstract fun bindAppearancePreferences(impl: PrefsAppearancePreferences): AppearancePreferences
}
