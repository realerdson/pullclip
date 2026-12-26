package com.pullclip.app.presentation.tile

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import com.pullclip.app.R

/** Android 13+: asks the system to offer the tile in a one-tap dialog. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun Context.requestAddClipboardTile() {
    getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, ClipboardTileService::class.java),
        getString(R.string.tile_label),
        Icon.createWithResource(this, R.drawable.ic_tile_download),
        mainExecutor,
    ) { /* result: added, already added or dismissed: nothing else to do */ }
}
