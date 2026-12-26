package com.pullclip.app.presentation.tile

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.pullclip.app.R
import com.pullclip.app.di.ApplicationScope
import com.pullclip.app.domain.usecase.GetClipboardLinkUseCase
import com.pullclip.app.domain.usecase.StartDownloadUseCase
import com.pullclip.app.domain.usecase.StartResult
import com.pullclip.app.domain.util.LinkParser
import com.pullclip.app.presentation.util.asString
import com.pullclip.app.presentation.util.toUiText
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Invisible trampoline launched by the Quick Settings tile. Android 10+ hands the clipboard
 * only to a focused window, so it waits for focus, reads the link, queues it and closes.
 * The download is queued on the application scope so closing this activity doesn't cancel it.
 */
@AndroidEntryPoint
class ClipboardDownloadActivity : ComponentActivity() {

    @Inject lateinit var getClipboardLink: GetClipboardLinkUseCase
    @Inject lateinit var startDownload: StartDownloadUseCase
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private var handled = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true

        val link = getClipboardLink()
        val readAt = SystemClock.uptimeMillis()
        Log.i(TAG, "Clipboard link: ${link != null}")
        val app = applicationContext

        if (link == null) {
            showToast(app, getString(R.string.tile_no_link), readAt)
        } else {
            showToast(app, getString(R.string.tile_starting, LinkParser.host(link)), readAt)
            appScope.launch {
                startDownload(link)
                    .onSuccess { result ->
                        if (result is StartResult.Resumed) showToast(app, app.getString(R.string.resumed_download), readAt)
                    }
                    .onFailure { error ->
                        Log.w(TAG, "Couldn't queue clipboard link: ${error.javaClass.simpleName}")
                        showToast(app, error.toUiText().asString(app), readAt)
                    }
            }
        }
        finish()
    }

    /**
     * Android 13+ shows its own "pasted from your clipboard" notice right after a read and it
     * replaces any toast shown at the same moment, so ours waits until that notice is gone.
     */
    private fun showToast(context: Context, text: String, readAt: Long) {
        appScope.launch(Dispatchers.Main) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                delay(SYSTEM_NOTICE_MS - (SystemClock.uptimeMillis() - readAt))
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val TAG = "ClipboardTile"
        const val SYSTEM_NOTICE_MS = 2_500L
    }
}
