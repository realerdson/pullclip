package com.pullclip.app.data.settings

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.pullclip.app.domain.model.ThemeMode
import com.pullclip.app.domain.repository.AppearancePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AppearancePreferences] in SharedPreferences. On Android 12+ the choice is also given to the
 * system (UiModeManager.setApplicationNightMode), so the window shown while the app starts,
 * before Compose draws, already has the right colours.
 */
@Singleton
class PrefsAppearancePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppearancePreferences {

    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    private val state = MutableStateFlow(
        prefs.getString(KEY_THEME, null)?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } } ?: ThemeMode.SYSTEM,
    )
    override val themeMode: StateFlow<ThemeMode> = state.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.name) }
        state.value = mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                when (mode) {
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        }
    }

    private companion object {
        const val KEY_THEME = "theme"
    }
}
