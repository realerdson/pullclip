package com.pullclip.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pullclip.app.data.music.PlaybackService
import com.pullclip.app.domain.model.ThemeMode
import com.pullclip.app.domain.repository.AppearancePreferences
import com.pullclip.app.presentation.PullClipRoot
import com.pullclip.app.presentation.share.IncomingLinks
import com.pullclip.app.presentation.theme.PullClipTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var incomingLinks: IncomingLinks
    @Inject lateinit var appearance: AppearancePreferences

    /** Goes up by one per link shared in while the app is open, so the UI can bring Home forward. */
    private val shares = mutableIntStateOf(0)

    /** Goes up by one each time the music notification is tapped, to show Now Playing. */
    private val openPlayer = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleShare(intent)
            if (intent?.action == PlaybackService.ACTION_OPEN_PLAYER) openPlayer.intValue++
        }
        setContent {
            val mode by appearance.themeMode.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's colours, not only the phone's setting.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            PullClipTheme(darkTheme = dark) { PullClipRoot(shareCount = shares.intValue, openPlayerCount = openPlayer.intValue) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (handleShare(intent)) shares.intValue++
        if (intent.action == PlaybackService.ACTION_OPEN_PLAYER) openPlayer.intValue++
    }

    /** "Share → PullClip" from any app: the reliable way to receive links on Android 10+. */
    private fun handleShare(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("text/") != true) return false
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return false
        incomingLinks.offer(text)
        return true
    }
}
