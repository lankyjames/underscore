package com.lankyjames.underscore.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import android.util.Log
import com.lankyjames.underscore.ui.Themes
import java.time.LocalDate
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Small UI settings that screens read directly (Compose state, saved in SharedPreferences).
 * Plex sign-in and server choices stay in [AppStore].
 */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    /** Minutes without a button press before the dashboard goes idle; 0 = never. */
    var idleMinutes by mutableIntStateOf(prefs.getInt(KEY_IDLE_MINUTES, DEFAULT_IDLE_MINUTES))
        private set

    /** The chosen theme's id (see Themes.all). */
    var themeId by mutableStateOf(prefs.getString(KEY_THEME, null) ?: Themes.Midnight.id)
        private set

    /** Switch to the holiday theme in its season (Halloween in October, winter Dec 1–Jan 6). */
    var seasonalThemes by mutableStateOf(prefs.getBoolean(KEY_SEASONAL, false))
        private set

    init {
        applyTheme()
    }

    fun setTheme(id: String) {
        themeId = id
        prefs.edit { putString(KEY_THEME, id) }
        applyTheme()
    }

    fun toggleSeasonalThemes() {
        seasonalThemes = !seasonalThemes
        prefs.edit { putBoolean(KEY_SEASONAL, seasonalThemes) }
        applyTheme()
    }

    /** Puts the right theme on screen (call again when the date may have changed, e.g. on start). */
    fun applyTheme(today: LocalDate = LocalDate.now()) {
        val next = (if (seasonalThemes) Themes.seasonal(today) else null) ?: Themes.byId(themeId)
        if (Themes.active != next) {
            Themes.active = next
            Log.i("Underscore", "Theme: ${next.name}${if (next.id != themeId) " (seasonal)" else ""}")
        }
    }

    /** Settings: steps through [IDLE_CHOICES]. */
    fun nextIdleMinutes() {
        val i = IDLE_CHOICES.indexOf(idleMinutes)
        idleMinutes = IDLE_CHOICES[(i + 1) % IDLE_CHOICES.size]
        prefs.edit { putInt(KEY_IDLE_MINUTES, idleMinutes) }
    }

    companion object {
        private const val KEY_IDLE_MINUTES = "idle_minutes"
        private const val KEY_THEME = "theme"
        private const val KEY_SEASONAL = "seasonal_themes"
        const val DEFAULT_IDLE_MINUTES = 5
        val IDLE_CHOICES = listOf(1, 2, 5, 10, 15, 30, 0)
    }
}
