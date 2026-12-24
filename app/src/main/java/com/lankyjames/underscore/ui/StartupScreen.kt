package com.lankyjames.underscore.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.lankyjames.underscore.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Lines for a slow start, shown under the status after a few seconds, one after another. */
private val SlowLines = listOf(
    "Still going. Plex is taking the scenic route.",
    "Good time to put the kettle on.",
    "Any second now. Probably.",
    "The fire's lit. The server's thinking about it.",
)

/**
 * The startup screen: the logo come to life (an ember sun breathing over a flowing Linen wave,
 * a fainter wave below like water, stars, a few embers drifting up), the wordmark, and the
 * status, small at the bottom, with a little attitude. A slow start adds a second line.
 */
@Composable
fun StartupScreen(message: String) {
    val fadeIn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fadeIn.animateTo(1f, tween(900)) }

    var slow by remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        delay(7_000)
        while (true) {
            slow = (slow + 1) % SlowLines.size
            delay(6_000)
        }
    }

    Box(Modifier.fillMaxSize().alpha(fadeIn.value)) {
        CozyScene(Modifier.fillMaxSize())
        HolidayBackdrop(Themes.active.decorations, Modifier.fillMaxSize(), snow = false)
        Column(
            Modifier.align(Alignment.Center).padding(top = 110.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.wordmark),
                contentDescription = "Underscore",
                colorFilter = ColorFilter.tint(AmbiencePalette.Linen),
                modifier = Modifier.width(276.dp).height(54.dp),
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).drawBehind {
                // Quiets a holiday scene behind the status, so the words stay easy to read.
                val shade = AmbiencePalette.Pine
                scale(1f, 0.24f) {
                    val r = maxOf(size.width * 0.72f, 190.dp.toPx())
                    drawCircle(Brush.radialGradient(0f to shade.copy(alpha = 0.88f), 0.6f to shade.copy(alpha = 0.7f), 1f to shade.copy(alpha = 0f), center = center, radius = r), r)
                }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = message,
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(300)) },
                label = "status",
            ) {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = AmbienceTokens.TextSecondary, textAlign = TextAlign.Center)
            }
            AnimatedContent(
                targetState = slow,
                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(400)) },
                label = "slow",
            ) { i ->
                Text(
                    if (i >= 0) SlowLines[i] else " ",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmbienceTokens.TextSecondary.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private class Star(val x: Float, val y: Float, val size: Float, val speed: Float, val phase: Float)
private class Ember(val x: Float, val drift: Float, val speed: Float, val phase: Float, val size: Float)
private class Flake(val x: Float, val speed: Float, val phase: Float, val size: Float, val sway: Float)

/** The animated logo scene. Redraws every frame, but only in the draw phase. */
@Composable
private fun CozyScene(modifier: Modifier = Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    val stars = remember {
        val r = Random(7)
        List(46) { Star(r.nextFloat(), r.nextFloat() * 0.62f, 0.8f + r.nextFloat() * 1.6f, 0.4f + r.nextFloat() * 0.9f, r.nextFloat() * 6.3f) }
    }
    val embers = remember {
        val r = Random(11)
        List(9) { Ember(r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, 0.035f + r.nextFloat() * 0.03f, r.nextFloat(), 1.2f + r.nextFloat() * 1.6f) }
    }

    val flakes = remember {
        val r = Random(13)
        List(70) { Flake(r.nextFloat(), 0.025f + r.nextFloat() * 0.035f, r.nextFloat(), 1f + r.nextFloat() * 2.2f, r.nextFloat() * 6.3f) }
    }
    val particles = Themes.active.particles

    Canvas(modifier) {
        val t = time
        // Dusk: pine at the top, a touch lighter toward the water.
        drawRect(Brush.verticalGradient(listOf(AmbiencePalette.Pine, AmbiencePalette.Pine, AmbiencePalette.Band)))

        val dp = density
        stars.forEach {
            val twinkle = 0.5f + 0.5f * sin(t * it.speed + it.phase)
            drawCircle(AmbiencePalette.Linen.copy(alpha = 0.10f + 0.35f * twinkle), it.size * dp, Offset(it.x * size.width, it.y * size.height))
        }

        // The logo's proportions: sun up and to the left of a two-crest wave.
        val cx = size.width / 2
        val cy = size.height * 0.42f
        val unit = 1.9f * dp // logo units → px (the banner motif is ~94 units wide)
        val sun = Offset(cx - 12 * unit + sin(t * 0.25f) * 2 * dp, cy - 31 * unit + sin(t * 0.5f) * 1.5f * dp)
        val breathe = 0.5f + 0.5f * sin(t * 2 * PI.toFloat() / 5f)
        drawCircle(
            Brush.radialGradient(
                listOf(AmbiencePalette.Ember.copy(alpha = 0.22f + 0.12f * breathe), AmbiencePalette.Ember.copy(alpha = 0f)),
                center = sun,
                radius = 70 * unit,
            ),
            70 * unit,
            sun,
        )
        drawCircle(AmbiencePalette.Ember, 16 * unit, sun)

        when (particles) {
            Particles.SNOW -> snow(flakes, t)
            Particles.EMBERS -> embers(embers, t, cx, cy, unit)
            Particles.NONE -> Unit
        }

        // The wave flows; a fainter, wider one below drifts the other way, like water.
        wave(cx, cy, 94 * unit, 7 * unit, phase = t * 0.9f, stroke = 8.5f * unit, alpha = 1f)
        wave(cx, cy + 18 * unit, 120 * unit, 4 * unit, phase = -t * 0.6f + 1f, stroke = 3f * unit, alpha = 0.28f)
    }
}

/** A few embers rising from behind the wave, swaying, fading out as they climb. */
private fun DrawScope.embers(embers: List<Ember>, t: Float, cx: Float, cy: Float, unit: Float) {
    embers.forEach {
        val life = (it.phase + t * it.speed) % 1f // 0 → 1 as it rises
        val x = cx + it.x * 40 * unit + sin(t * 0.8f + it.drift * 3f) * 6 * unit
        val y = cy - 4 * unit - life * 120 * unit
        val alpha = (if (life < 0.15f) life / 0.15f else 1f - (life - 0.15f) / 0.85f) * 0.8f
        drawCircle(AmbiencePalette.Ember.copy(alpha = alpha.coerceIn(0f, 1f)), it.size * density, Offset(x, y))
    }
}

/** Winter: slow snow across the whole sky, swaying as it falls. */
private fun DrawScope.snow(flakes: List<Flake>, t: Float) {
    flakes.forEach {
        val fall = (it.phase + t * it.speed) % 1f
        val x = it.x * size.width + sin(t * 0.6f + it.sway) * 14 * density
        val y = -10 * density + fall * (size.height + 20 * density)
        drawCircle(AmbiencePalette.Linen.copy(alpha = 0.35f + 0.4f * (it.size / 3.2f)), it.size * density, Offset(x, y))
    }
}

/** Two full sine periods across [width], centred on [cx], drawn as a rounded stroke. */
private fun DrawScope.wave(cx: Float, cy: Float, width: Float, amp: Float, phase: Float, stroke: Float, alpha: Float) {
    val path = Path()
    val steps = 64
    for (i in 0..steps) {
        val f = i / steps.toFloat()
        val x = cx - width / 2 + f * width
        val y = cy - amp * sin(f * 4 * PI.toFloat() + phase)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, AmbiencePalette.Linen.copy(alpha = alpha), style = Stroke(width = stroke, cap = StrokeCap.Round))
}

/** The startup screen stays up at least this long, however fast the app is ready. */
private const val MIN_STARTUP_MS = 5_000L

/**
 * Time to read a status line: about 0.17 s a word plus a beat, never under 1.1 s. A normal
 * startup passes through five lines, so this lands around 6.5 s in all.
 */
private fun readingMs(text: String): Long =
    maxOf(1_100L, 300L + 170L * text.split(' ').count { it.isNotBlank() })

/**
 * Paces the startup screen. Every status the app passes through is queued and shown in turn
 * for at least its reading time, and the screen stays up at least [MIN_STARTUP_MS] in total,
 * however fast the app is ready. Returns the status to show, or null once startup is over
 * (the last status has been read, the minimum has passed, and the app has left Loading).
 * Only the app's first loading; later Loading states show straight away.
 */
@Composable
fun rememberStartupStatus(state: UiState): String? {
    var done by rememberSaveable { mutableStateOf(false) }
    val queue = remember { mutableStateListOf<String>() }
    var index by remember { mutableIntStateOf(0) }
    val current by rememberUpdatedState(state)
    LaunchedEffect(state) {
        val message = (state as? UiState.Loading)?.message
        if (!done && message != null && queue.lastOrNull() != message) queue.add(message)
    }
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        val start = SystemClock.uptimeMillis()
        var shownAt = start
        while (true) {
            delay(100)
            val now = SystemClock.uptimeMillis()
            val message = queue.getOrNull(index)
            if (message != null && now - shownAt < readingMs(message)) continue
            if (index < queue.lastIndex) {
                index++
                shownAt = now
                continue
            }
            if (current !is UiState.Loading && now - start >= MIN_STARTUP_MS) {
                Log.i("Underscore", "Startup screen: ${queue.size} status line(s) over ${(now - start) / 100 / 10.0}s")
                done = true
                break
            }
        }
    }
    return if (done) null else queue.getOrNull(index) ?: (state as? UiState.Loading)?.message.orEmpty()
}
