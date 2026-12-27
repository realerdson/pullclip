package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.DownloadOptions
import kotlinx.coroutines.flow.StateFlow

/** The download choices the user made last, kept between app starts (the tile uses them too). */
interface DownloadPreferences {
    val options: StateFlow<DownloadOptions>
    fun setAudioOnly(value: Boolean)
    fun setHighQuality(value: Boolean)
    fun setMp3(value: Boolean)
}
