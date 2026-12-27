package com.pullclip.app.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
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
import com.pullclip.app.R
import com.pullclip.app.presentation.screens.downloads.DownloadsScreen
import com.pullclip.app.domain.model.Download
import com.pullclip.app.domain.model.MediaKind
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

private data class Tab(val route: Any, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, R.string.home, Icons.Rounded.Home),
    Tab(DownloadsRoute, R.string.downloads, Icons.Rounded.Download),
    Tab(GalleryRoute, R.string.gallery, Icons.Rounded.PhotoLibrary),
)

/** Pictures open in the photo viewer (with the rest of their post); videos and sound in the player. */
private fun NavHostController.open(download: Download) = navigate(
    if (download.kind == MediaKind.IMAGE) PhotoViewerRoute(download.id, download.batchId ?: -1) else PlayerRoute(download.id),
)

@Composable
fun PullClipRoot(shareCount: Int = 0) {
    val navController = rememberNavController()
    // A link shared in while Settings, the player or Downloads is open: show it on Home.
    LaunchedEffect(shareCount) {
        // Home is always at the bottom of the back stack, so popping to it works from any screen.
        if (shareCount > 0) navController.popBackStack(HomeRoute, inclusive = false)
    }
    val snackbar = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showTabs = destination != null && tabs.any { destination.hasRoute(it.route::class) }

    Box(Modifier.fillMaxSize().background(PullClipTheme.colors.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            // A transparent container has no matching content colour, so name it: else text is black in dark mode.
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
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
            },
        ) { padding ->
            NavHost(navController, startDestination = HomeRoute, modifier = Modifier.padding(padding)) {
                composable<HomeRoute> {
                    HomeScreen(
                        snackbar = snackbar,
                        onOpenDownloads = { navController.switchTab(DownloadsRoute) },
                        onOpenDownload = { navController.open(it) },
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                    )
                }
                composable<DownloadsRoute> {
                    DownloadsScreen(onOpenDownload = { navController.open(it) })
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
            }
        }
    }
}

private fun NavHostController.switchTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
