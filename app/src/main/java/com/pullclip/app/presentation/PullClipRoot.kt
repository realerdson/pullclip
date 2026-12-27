package com.pullclip.app.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pullclip.app.R
import com.pullclip.app.presentation.screens.downloads.DownloadsScreen
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.DownloadStatus
import com.pullclip.app.domain.model.MediaKind
import com.pullclip.app.presentation.screens.music.EqualizerScreen
import com.pullclip.app.presentation.screens.music.MiniPlayer
import com.pullclip.app.presentation.screens.music.MusicCollection
import com.pullclip.app.presentation.screens.music.MusicCollectionScreen
import com.pullclip.app.presentation.screens.music.MusicScreen
import com.pullclip.app.presentation.screens.music.NowPlayingScreen
import com.pullclip.app.presentation.screens.music.NowPlayingViewModel
import com.pullclip.app.presentation.screens.gallery.GalleryScreen
import com.pullclip.app.presentation.screens.gallery.PhotoViewerScreen
import com.pullclip.app.presentation.screens.home.HomeScreen
import com.pullclip.app.presentation.screens.player.PlayerScreen
import com.pullclip.app.presentation.screens.settings.SettingsScreen
import com.pullclip.app.presentation.theme.PullClipTheme
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object DownloadsRoute
@Serializable data class PlayerRoute(val downloadId: Long)
@Serializable data object GalleryRoute

/** Photos from [downloadId] on: those of post [batchId], or with -1 all of them. */
@Serializable data class PhotoViewerRoute(val downloadId: Long, val batchId: Long = -1)
@Serializable data object SettingsRoute
@Serializable data object MusicRoute
@Serializable data object NowPlayingRoute
@Serializable data object EqualizerRoute

/** One album ([id], [key] its title), artist ([key]), folder ([key] its path), playlist ([id]) or the favourites. */
@Serializable data class MusicCollectionRoute(val kind: String, val id: Long = 0, val key: String = "") {
    fun toCollection(): MusicCollection = when (kind) {
        ALBUM -> MusicCollection.OfAlbum(id, key)
        ARTIST -> MusicCollection.OfArtist(key)
        FOLDER -> MusicCollection.OfFolder(key)
        PLAYLIST -> MusicCollection.OfPlaylist(id)
        else -> MusicCollection.Favourites
    }

    companion object {
        private const val ALBUM = "album"
        private const val ARTIST = "artist"
        private const val FOLDER = "folder"
        private const val PLAYLIST = "playlist"
        private const val FAVOURITES = "favourites"

        fun of(collection: MusicCollection) = when (collection) {
            is MusicCollection.OfAlbum -> MusicCollectionRoute(ALBUM, collection.id, collection.title)
            is MusicCollection.OfArtist -> MusicCollectionRoute(ARTIST, key = collection.name)
            is MusicCollection.OfFolder -> MusicCollectionRoute(FOLDER, key = collection.path)
            is MusicCollection.OfPlaylist -> MusicCollectionRoute(PLAYLIST, collection.id)
            MusicCollection.Favourites -> MusicCollectionRoute(FAVOURITES)
        }
    }
}

private data class Tab(val route: Any, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, R.string.home, Icons.Rounded.Home),
    Tab(DownloadsRoute, R.string.downloads, Icons.Rounded.Download),
    Tab(GalleryRoute, R.string.gallery, Icons.Rounded.PhotoLibrary),
    Tab(MusicRoute, R.string.music, Icons.Rounded.LibraryMusic),
)

/**
 * Pictures open in the photo viewer (with the rest of their post), finished songs in the music
 * player (with the other downloaded songs), and videos, or what isn't finished, in the player.
 */
private fun NavHostController.open(download: Download, music: NowPlayingViewModel) = when {
    download.kind == MediaKind.IMAGE -> navigate(PhotoViewerRoute(download.id, download.batchId ?: -1))
    download.kind == MediaKind.AUDIO && download.status == DownloadStatus.COMPLETED && download.contentUri != null -> {
        music.playDownload(download)
        navigate(NowPlayingRoute) { launchSingleTop = true }
    }
    else -> navigate(PlayerRoute(download.id))
}

/**
 * [shareCount] goes up when a link is shared in; [openPlayerCount] when the music notification
 * is tapped.
 */
@Composable
fun PullClipRoot(shareCount: Int = 0, openPlayerCount: Int = 0) {
    val navController = rememberNavController()
    // Lives as long as the activity: the mini player and the notification's way in.
    val music: NowPlayingViewModel = hiltViewModel()
    LaunchedEffect(openPlayerCount) {
        if (openPlayerCount > 0) navController.navigate(NowPlayingRoute) { launchSingleTop = true }
    }
    // A link shared in while Settings, the player or Downloads is open: show it on Home.
    LaunchedEffect(shareCount) {
        // Home is always at the bottom of the back stack, so popping to it works from any screen.
        if (shareCount > 0) navController.popBackStack(HomeRoute, inclusive = false)
    }
    val snackbar = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showTabs = destination != null && tabs.any { destination.hasRoute(it.route::class) }
    val showMiniPlayer = showTabs || destination?.hasRoute(MusicCollectionRoute::class) == true
    // Now Playing draws behind the status and navigation bars itself.
    val fullScreen = destination?.hasRoute(NowPlayingRoute::class) == true

    Box(Modifier.fillMaxSize().background(PullClipTheme.colors.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            // A transparent container has no matching content colour, so name it: else text is black in dark mode.
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) },
            contentWindowInsets = if (fullScreen) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
            bottomBar = {
                Column {
                    if (showMiniPlayer) MiniPlayer(onOpen = { navController.navigate(NowPlayingRoute) { launchSingleTop = true } }, viewModel = music)
                    if (showTabs) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            tabs.forEach { tab ->
                                NavigationBarItem(
                                    selected = destination.hasRoute(tab.route::class),
                                    onClick = { navController.switchTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = null) },
                                    label = { Text(stringResource(tab.label)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(navController, startDestination = HomeRoute, modifier = Modifier.padding(padding)) {
                composable<HomeRoute> {
                    HomeScreen(
                        snackbar = snackbar,
                        onOpenDownloads = { navController.switchTab(DownloadsRoute) },
                        onOpenDownload = { navController.open(it, music) },
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                    )
                }
                composable<DownloadsRoute> {
                    DownloadsScreen(onOpenDownload = { navController.open(it, music) })
                }
                composable<GalleryRoute> {
                    GalleryScreen(onOpenPhoto = { navController.navigate(PhotoViewerRoute(it.id)) })
                }
                composable<PhotoViewerRoute> {
                    PhotoViewerScreen(onBack = { navController.popBackStack() })
                }
                composable<PlayerRoute> {
                    PlayerScreen(onBack = { navController.popBackStack() })
                }
                composable<SettingsRoute> {
                    SettingsScreen(onBack = { navController.popBackStack() })
                }
                composable<MusicRoute> {
                    MusicScreen(
                        onOpenCollection = { navController.navigate(MusicCollectionRoute.of(it)) },
                        onOpenPlayer = { navController.navigate(NowPlayingRoute) { launchSingleTop = true } },
                        onOpenEqualizer = { navController.navigate(EqualizerRoute) },
                    )
                }
                composable<MusicCollectionRoute> { entry ->
                    MusicCollectionScreen(
                        collection = entry.toRoute<MusicCollectionRoute>().toCollection(),
                        onBack = { navController.popBackStack() },
                        onOpenPlayer = { navController.navigate(NowPlayingRoute) { launchSingleTop = true } },
                    )
                }
                composable<NowPlayingRoute> {
                    NowPlayingScreen(
                        onBack = { navController.popBackStack() },
                        onOpenEqualizer = { navController.navigate(EqualizerRoute) },
                    )
                }
                composable<EqualizerRoute> {
                    EqualizerScreen(onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

private fun NavHostController.switchTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
