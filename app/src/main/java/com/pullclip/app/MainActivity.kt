package com.pullclip.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.pullclip.app.presentation.PullClipRoot
import com.pullclip.app.presentation.share.IncomingLinks
import com.pullclip.app.presentation.theme.PullClipTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var incomingLinks: IncomingLinks

    /** Goes up by one per link shared in while the app is open, so the UI can bring Home forward. */
    private val shares = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            PullClipTheme { PullClipRoot(shareCount = shares.intValue) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (handleShare(intent)) shares.intValue++
    }

    /** "Share → PullClip" from any app: the reliable way to receive links on Android 10+. */
    private fun handleShare(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("text/") != true) return false
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return false
        incomingLinks.offer(text)
        return true
    }
}
