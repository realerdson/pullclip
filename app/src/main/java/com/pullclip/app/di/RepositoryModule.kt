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
import com.pullclip.app.data.music.AndroidAudioEffects
import com.pullclip.app.data.music.ITunesTrackInfo
import com.pullclip.app.data.music.LocalArtworkRepository
import com.pullclip.app.data.music.MediaControllerMusicPlayer
import com.pullclip.app.data.music.MediaStoreMusicLibrary
import com.pullclip.app.data.music.PrefsMusicPreferences
import com.pullclip.app.data.music.RoomPlaylistRepository
import com.pullclip.app.domain.repository.ArtworkRepository
import com.pullclip.app.domain.repository.AudioEffects
import com.pullclip.app.domain.repository.MusicLibrary
import com.pullclip.app.domain.repository.MusicPlayer
import com.pullclip.app.domain.repository.MusicPreferences
import com.pullclip.app.domain.repository.PlaylistRepository
import com.pullclip.app.domain.repository.TrackInfoLookup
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
    @Binds abstract fun bindMusicLibrary(impl: MediaStoreMusicLibrary): MusicLibrary
    @Binds abstract fun bindPlaylistRepository(impl: RoomPlaylistRepository): PlaylistRepository
    @Binds abstract fun bindTrackInfoLookup(impl: ITunesTrackInfo): TrackInfoLookup
    @Binds abstract fun bindArtworkRepository(impl: LocalArtworkRepository): ArtworkRepository
    @Binds abstract fun bindMusicPlayer(impl: MediaControllerMusicPlayer): MusicPlayer
    @Binds abstract fun bindMusicPreferences(impl: PrefsMusicPreferences): MusicPreferences
    @Binds abstract fun bindAudioEffects(impl: AndroidAudioEffects): AudioEffects
}
