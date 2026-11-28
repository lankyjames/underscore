package com.lankyjames.underscore.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

    /** Settings: steps through [IDLE_CHOICES]. */
    fun nextIdleMinutes() {
        val i = IDLE_CHOICES.indexOf(idleMinutes)
        idleMinutes = IDLE_CHOICES[(i + 1) % IDLE_CHOICES.size]
        prefs.edit { putInt(KEY_IDLE_MINUTES, idleMinutes) }
    }

    companion object {
        private const val KEY_IDLE_MINUTES = "idle_minutes"
        const val DEFAULT_IDLE_MINUTES = 5
        val IDLE_CHOICES = listOf(1, 2, 5, 10, 15, 30, 0)
    }
}
