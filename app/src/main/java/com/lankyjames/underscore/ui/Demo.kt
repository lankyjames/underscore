package com.lankyjames.underscore.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.lankyjames.underscore.history.SavedScene
import com.lankyjames.underscore.history.SpotifyContext
import com.lankyjames.underscore.spotify.NowPlaying
import com.lankyjames.underscore.weather.WeatherNow
import kotlin.random.Random

/**
 * Debug builds only: a demo mode for screenshots (README). Swaps personal details for neutral
 * ones where state reaches the screens: server and user names, the weather town, Spotify's
 * track and album art, and the "Recently on Spotify" names and covers. Video titles and
 * thumbnails stay. Toggled with `am broadcast … --es cmd demo --ez on true|false`; not saved.
 */
object Demo {
    var on by mutableStateOf(false)

    private const val SERVER = "Home Server"
    private const val USER = "demo"

    /** The real server name, so it can be swapped out of loading messages too. */
    private var realServer: String? = null

    fun state(state: UiState): UiState {
        when (state) {
            is UiState.Home -> realServer = state.serverName
            is UiState.Library -> realServer = state.serverName
            else -> Unit
        }
        if (!on) return state
        return when (state) {
            is UiState.Home -> state.copy(serverName = SERVER, userName = USER)
            is UiState.Library -> state.copy(serverName = SERVER, userName = USER)
            is UiState.Settings -> state.copy(
                serverName = SERVER,
                userName = USER,
                weatherPlace = state.weatherPlace?.copy(name = "Springfield", admin1 = "Illinois", country = "United States"),
                query = "",
                results = emptyList(),
            )
            is UiState.Loading -> realServer?.let { state.copy(message = state.message.replace(it, SERVER)) } ?: state
            else -> state
        }
    }

    fun weather(weather: WeatherNow?): WeatherNow? =
        if (!on || weather == null) weather else weather.copy(place = weather.place.copy(name = "Springfield", admin1 = "Illinois", country = "United States"))

    fun nowPlaying(real: NowPlaying?): NowPlaying? {
        if (!on || real == null || !real.hasTrack) return real
        return real.copy(title = "Evening Drift", artist = "The Quiet Hours", album = "Low Light", art = demoArt)
    }

    private val demoArt: Bitmap by lazy { cover(3) }

    /** Debug: a screen to show over everything for a screenshot ("signin"), or null. */
    var preview by mutableStateOf<String?>(null)

    fun spotifyRecent(real: List<SpotifyContext>): List<SpotifyContext> {
        if (!on) return real
        val now = System.currentTimeMillis()
        return listOf("Late Night Jazz", "Rainy Day Piano", "Slow Mornings", "Lo-Fi Reading", "Fireside Folk")
            .mapIndexed { i, name -> SpotifyContext("demo:playlist:$i", name, "demo:$i", now - i * 3_600_000L) }
    }

    fun scenes(real: List<SavedScene>): List<SavedScene> =
        if (!on) real else real.map { if (it.spotifyUri != null) it.copy(spotifyName = "Late Night Jazz") else it }

    /** The sign-in screen as a first-time user sees it, with a made-up code and a decorative (non-scanning) QR. */
    fun signIn(): UiState.SignIn =
        UiState.SignIn(code = "7KQ2", qr = fakeQr(), expiresAtMs = System.currentTimeMillis() + 14 * 60_000L)

    private val coverColors = listOf(
        0xFF3B5B7A to 0xFFD9A066, 0xFF5A3E6B to 0xFFE39B8B, 0xFF2F5D50 to 0xFFB9D08B,
        0xFF6B4A2F to 0xFFE8C07D, 0xFF34405F to 0xFF8FB7D9,
    )

    /** A plain two-tone cover with a soft disc, as a stand-in for album art. */
    fun cover(seed: Int, size: Int = 300): Bitmap {
        val (a, b) = coverColors[seed % coverColors.size]
        val bmp = createBitmap(size, size)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), a.toInt(), b.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = null
        p.color = 0x33FFFFFF
        c.drawCircle(size * 0.68f, size * 0.36f, size * 0.2f, p)
        p.color = 0x22000000
        c.drawRect(0f, size * 0.72f, size.toFloat(), size.toFloat(), p)
        return bmp
    }

    private fun fakeQr(): ImageBitmap {
        val cells = 29
        val px = 10
        val bmp = createBitmap(cells * px, cells * px)
        val c = Canvas(bmp)
        val p = Paint().apply { color = android.graphics.Color.WHITE }
        c.drawRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), p)
        p.color = android.graphics.Color.BLACK
        val r = Random(42)
        fun finder(x: Int, y: Int) {
            c.drawRect((x * px).toFloat(), (y * px).toFloat(), ((x + 7) * px).toFloat(), ((y + 7) * px).toFloat(), p)
            p.color = android.graphics.Color.WHITE
            c.drawRect(((x + 1) * px).toFloat(), ((y + 1) * px).toFloat(), ((x + 6) * px).toFloat(), ((y + 6) * px).toFloat(), p)
            p.color = android.graphics.Color.BLACK
            c.drawRect(((x + 2) * px).toFloat(), ((y + 2) * px).toFloat(), ((x + 5) * px).toFloat(), ((y + 5) * px).toFloat(), p)
        }
        for (y in 0 until cells) for (x in 0 until cells) {
            val inFinder = (x < 8 && y < 8) || (x > cells - 9 && y < 8) || (x < 8 && y > cells - 9)
            if (!inFinder && r.nextFloat() < 0.45f) c.drawRect((x * px).toFloat(), (y * px).toFloat(), ((x + 1) * px).toFloat(), ((y + 1) * px).toFloat(), p)
        }
        finder(0, 0)
        finder(cells - 7, 0)
        finder(0, cells - 7)
        return bmp.asImageBitmap()
    }
}

/** Demo covers for "Recently on Spotify" (image "demo:N"). */
@Composable
fun DemoCover(image: String, modifier: Modifier = Modifier) {
    val seed = image.removePrefix("demo:").toIntOrNull() ?: 0
    val colors = listOf(
        Color(0xFF3B5B7A) to Color(0xFFD9A066), Color(0xFF5A3E6B) to Color(0xFFE39B8B), Color(0xFF2F5D50) to Color(0xFFB9D08B),
        Color(0xFF6B4A2F) to Color(0xFFE8C07D), Color(0xFF34405F) to Color(0xFF8FB7D9),
    )
    val (a, b) = colors[seed % colors.size]
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b))))
}
