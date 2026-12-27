package com.pullclip.app.domain.repository

import com.pullclip.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.StateFlow

/** How the app looks, kept between app starts. */
interface AppearancePreferences {
    val themeMode: StateFlow<ThemeMode>
    fun setThemeMode(mode: ThemeMode)
}
