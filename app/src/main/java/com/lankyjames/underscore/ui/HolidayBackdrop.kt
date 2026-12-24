package com.lankyjames.underscore.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Which simple shapes a holiday theme scatters behind the screens. */
enum class Decorations {
    NONE, WINTER, HALLOWEEN, DAWN, FIREWORKS, LABOR, LANDSCAPE, LEAVES, BLOSSOMS, FIREFLIES,
    CELEBRATION, FIRST_LIGHT, HEARTS, CLOVER, EGGS, PLANET, POPPIES, NEW_STAR, STRIPES,
}

/**
 * Low-detail holiday scenes behind the screens. Each one shows what the day is about, and holidays
 * with older seasonal roots show those (Samhain, Yule, Ostara). The scenes are in HolidayScenes.kt
 * and HolidayShapes.kt; faint stars for all. Faint on purpose (the screens'
 * text sits on top), and slowly moving so nothing stays put on an OLED for hours. Only the
 * draw phase reads the clock, so it never recomposes the screen above it.
 *
 * [snow] false leaves the snowflakes out (the startup scene already has its own snow). [captions] false leaves out a scene's words, for screens whose own text would run into them.
 */
@Composable
fun HolidayBackdrop(decorations: Decorations, modifier: Modifier = Modifier, snow: Boolean = true, captions: Boolean = true) {
    if (decorations == Decorations.NONE) return
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    val layout = remember(decorations) { Layout(Random(if (decorations == Decorations.WINTER) 21 else 31)) }
    val measurer = rememberTextMeasurer(cacheSize = 40).takeIf { captions }
    Canvas(modifier) {
        val t = time
        val faint = AmbiencePalette.Linen
        val ground = AmbiencePalette.Pine
        val people = lerp(ground, faint, 0.25f)
        stars(layout, t, faint.copy(alpha = 0.10f))
        when (decorations) {
            Decorations.WINTER -> {
                solsticeSun(t, AmbiencePalette.Flame)
                treeline(faint.copy(alpha = 0.07f))
                yuleLog(t, AmbiencePalette.Flame, lerp(AmbiencePalette.Coral, AmbiencePalette.Flame, 0.35f), lerp(AmbiencePalette.Coral, faint, 0.15f), ground)
                if (snow) snowflakes(layout, t, faint.copy(alpha = 0.10f))
            }
            Decorations.HALLOWEEN -> {
                pumpkins(AmbiencePalette.Ember.copy(alpha = 0.16f), AmbiencePalette.Sage.copy(alpha = 0.14f))
                bats(layout, t, AmbiencePalette.Mist.copy(alpha = 0.2f))
                samhain(t, AmbiencePalette.Flame, AmbiencePalette.Ember, faint, ground)
            }
            Decorations.DAWN -> {
                dawn(t, AmbiencePalette.Ember)
                march(t, people)
            }
            Decorations.FIREWORKS -> {
                fireworks(t, listOf(AmbiencePalette.Ember, AmbiencePalette.Linen, AmbiencePalette.Mist))
                thirteen(t, measurer, faint)
            }
            Decorations.LABOR -> labor(t, measurer, people, lerp(ground, AmbiencePalette.Ember, 0.42f), lerp(ground, AmbiencePalette.Mist, 0.28f), faint.copy(alpha = 0.55f))
            Decorations.LANDSCAPE -> {
                landscape(faint)
                peoples(t, measurer, people, AmbiencePalette.Ember.copy(alpha = 0.62f))
            }
            Decorations.LEAVES -> {
                leaves(layout, t, listOf(AmbiencePalette.Ember.copy(alpha = 0.18f), AmbiencePalette.Coral.copy(alpha = 0.15f)))
                sharedTable(t, people, lerp(ground, AmbiencePalette.Ember, 0.34f), lerp(ground, faint, 0.42f), AmbiencePalette.Flame, listOf(AmbiencePalette.Ember, AmbiencePalette.Coral, AmbiencePalette.Sage).map { lerp(ground, it, 0.5f) })
            }
            Decorations.BLOSSOMS -> blossoms(layout, t, AmbiencePalette.Ember.copy(alpha = 0.34f), faint.copy(alpha = 0.22f))
            Decorations.FIREFLIES -> fireflies(layout, t, AmbiencePalette.Ember, faint.copy(alpha = 0.09f))
            Decorations.CELEBRATION -> {
                val gold = AmbiencePalette.Ember
                fireworks(t, listOf(gold, AmbiencePalette.Linen, AmbiencePalette.Mist), strength = 0.3f)
                skyline(layout, t, faint.copy(alpha = 0.055f), gold.copy(alpha = 0.3f))
                clockTower(java.time.LocalTime.now(), lerp(ground, faint, 0.11f), lerp(ground, gold, 0.62f), ground)
                confetti(layout, t, listOf(gold.copy(alpha = 0.34f), faint.copy(alpha = 0.2f), AmbiencePalette.Mist.copy(alpha = 0.24f)), count = 30)
            }
            Decorations.FIRST_LIGHT -> {
                val gold = AmbiencePalette.Ember
                val rose = AmbiencePalette.Coral
                // On the startup screen (no snow) the logo's own sun is the one rising.
                firstLight(t, gold, rose, AmbiencePalette.Pine, startup = !snow)
                balloons(t, listOf(gold, rose, AmbiencePalette.Sage, AmbiencePalette.Mist), faint, AmbiencePalette.Pine)
                foothills(gold, rose, AmbiencePalette.Pine)
                gulls(layout, t, faint.copy(alpha = 0.2f))
                confetti(layout, t, listOf(gold.copy(alpha = 0.42f), rose.copy(alpha = 0.36f), faint.copy(alpha = 0.28f)), count = 26)
            }
            Decorations.HEARTS -> {
                hearts(layout, t, AmbiencePalette.Ember.copy(alpha = 0.2f), faint.copy(alpha = 0.18f))
                lovebirds(t, lerp(ground, AmbiencePalette.Ember, 0.55f), lerp(ground, faint, 0.42f), lerp(ground, AmbiencePalette.Mist, 0.24f), AmbiencePalette.Ember.copy(alpha = 0.7f))
            }
            Decorations.CLOVER -> {
                standingStones(lerp(ground, faint, 0.22f), lerp(ground, AmbiencePalette.Ember, 0.75f), lerp(ground, AmbiencePalette.Ember, 0.13f), lerp(ground, AmbiencePalette.Ember, 0.08f))
                clover(t, AmbiencePalette.Ember.copy(alpha = 0.17f), AmbiencePalette.Ember.copy(alpha = 0.45f))
            }
            Decorations.EGGS -> {
                equinox(t, AmbiencePalette.Flame, AmbiencePalette.Mist)
                hare(t, lerp(ground, faint, 0.26f))
                eggs(listOf(AmbiencePalette.Ember, AmbiencePalette.Sage, AmbiencePalette.Coral).map { lerp(AmbiencePalette.Pine, it, 0.34f) }, faint.copy(alpha = 0.22f))
                grass(t, AmbiencePalette.Sage.copy(alpha = 0.13f))
                butterflies(layout, t, listOf(AmbiencePalette.Ember.copy(alpha = 0.24f), faint.copy(alpha = 0.16f)))
            }
            Decorations.PLANET -> planet(t, AmbiencePalette.Ember, AmbiencePalette.Sage.copy(alpha = 0.13f), faint.copy(alpha = 0.08f), AmbiencePalette.Pine)
            Decorations.POPPIES -> {
                remembrance(t, lerp(ground, faint, 0.2f), lerp(ground, faint, 0.45f), lerp(ground, AmbiencePalette.Ember, 0.75f), lerp(ground, faint, 0.75f))
                poppies(t, lerp(ground, AmbiencePalette.Ember, 0.42f), lerp(ground, AmbiencePalette.Sage, 0.24f), lerp(ground, AmbiencePalette.Ember, 0.12f))
            }
            Decorations.NEW_STAR -> juneteenth(t, measurer, faint, AmbiencePalette.Ember, AmbiencePalette.Mist, ground)
            Decorations.STRIPES -> {
                stripes(t, AmbiencePalette.Ember.copy(alpha = 0.13f), faint.copy(alpha = 0.06f))
                thanks(t, measurer, faint)
            }
            Decorations.NONE -> Unit
        }
    }
}

/** Fixed random placements, so the shapes don't jump around between frames. */
internal class Layout(r: Random) {
    val stars = List(14) { floatArrayOf(r.nextFloat(), r.nextFloat() * 0.45f, 5f + r.nextFloat() * 6f, r.nextFloat() * 6.3f) }
    val flakes = List(12) { floatArrayOf(r.nextFloat(), r.nextFloat(), 9f + r.nextFloat() * 9f, 0.012f + r.nextFloat() * 0.01f) }
    val leaves = List(14) { floatArrayOf(r.nextFloat(), r.nextFloat(), 14f + r.nextFloat() * 12f, 0.01f + r.nextFloat() * 0.01f) }
    val flies = List(16) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.3f, 0.08f + r.nextFloat() * 0.12f) }
    val bats = List(5) { floatArrayOf(r.nextFloat(), 0.1f + r.nextFloat() * 0.45f, 38f + r.nextFloat() * 22f, 0.006f + r.nextFloat() * 0.006f) }

    // New lists go last, so the older themes keep the placements they were tuned with.
    val confetti = List(30) { floatArrayOf(r.nextFloat(), r.nextFloat(), 8f + r.nextFloat() * 6f, 0.018f + r.nextFloat() * 0.018f) }
    /** Height (of the tallest), width (of its slot), and a seed for its lit windows. */
    val towers = List(17) { floatArrayOf(0.3f + r.nextFloat() * 0.7f, 0.62f + r.nextFloat() * 0.34f, r.nextFloat()) }
}

private fun DrawScope.stars(layout: Layout, t: Float, color: Color) {
    layout.stars.forEach { (x, y, r, phase) ->
        val twinkle = 0.55f + 0.45f * sin(t * 0.7f + phase)
        drawPath(star(Offset(x * size.width, y * size.height), r * density), color.copy(alpha = color.alpha * twinkle))
    }
}

/** A five-pointed star. */
internal fun star(c: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r else r * 0.45f
        val a = -PI / 2 + i * PI / 5
        val p = Offset(c.x + radius * cos(a).toFloat(), c.y + radius * sin(a).toFloat())
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

/** Pine trees along the bottom edge: stacked triangles on a short trunk. */
private fun DrawScope.treeline(color: Color) {
    val heights = listOf(0.55f, 0.8f, 0.62f, 1f, 0.7f, 0.5f, 0.9f, 0.6f, 0.75f, 0.52f, 0.85f)
    val step = size.width / heights.size
    heights.forEachIndexed { i, h ->
        val treeH = (70 + 90 * h) * density
        val x = step * (i + 0.5f) + (if (i % 2 == 0) -0.12f else 0.1f) * step
        tree(Offset(x, size.height), treeH, color)
    }
}

private fun DrawScope.tree(base: Offset, h: Float, color: Color) {
    val w = h * 0.55f
    drawRect(color, Offset(base.x - w * 0.06f, base.y - h * 0.12f), Size(w * 0.12f, h * 0.12f))
    for (tier in 0 until 3) {
        val tierBottom = base.y - h * 0.1f - tier * h * 0.26f
        val tierW = w * (1f - tier * 0.25f)
        val tierH = h * 0.42f
        drawPath(
            Path().apply {
                moveTo(base.x - tierW / 2, tierBottom)
                lineTo(base.x + tierW / 2, tierBottom)
                lineTo(base.x, tierBottom - tierH)
                close()
            },
            color,
        )
    }
}

/** Six-armed flakes falling very slowly and turning. */
private fun DrawScope.snowflakes(layout: Layout, t: Float, color: Color) {
    layout.flakes.forEach { (x, y0, r, speed) ->
        val y = ((y0 + t * speed) % 1.1f - 0.05f) * size.height
        val cx = x * size.width + sin(t * 0.3f + y0 * 6f) * 16 * density
        val radius = r * density
        rotate(degrees = t * 6f + y0 * 60f, pivot = Offset(cx, y)) {
            for (arm in 0 until 3) {
                val a = arm * PI / 3
                val dx = (radius * cos(a)).toFloat()
                val dy = (radius * sin(a)).toFloat()
                drawLine(color, Offset(cx - dx, y - dy), Offset(cx + dx, y + dy), strokeWidth = 1.6f * density, cap = StrokeCap.Round)
            }
        }
    }
}

/** A few pumpkins sitting along the bottom edge: three overlapping lobes and a stem. */
private fun DrawScope.pumpkins(body: Color, stem: Color) {
    val spots = listOf(0.07f to 1f, 0.2f to 0.7f, 0.78f to 0.85f, 0.9f to 1.15f, 0.5f to 0.6f)
    spots.forEach { (fx, scale) ->
        val w = 90 * scale * density
        val h = 64 * scale * density
        val cx = fx * size.width
        val bottom = size.height - 10 * density
        val top = bottom - h
        drawOval(body, Offset(cx - w * 0.5f, top), Size(w * 0.55f, h))
        drawOval(body, Offset(cx - w * 0.05f, top), Size(w * 0.55f, h))
        drawOval(body, Offset(cx - w * 0.28f, top - h * 0.02f), Size(w * 0.56f, h * 1.02f))
        drawRoundRect(stem, Offset(cx - w * 0.04f, top - h * 0.2f), Size(w * 0.08f, h * 0.24f), androidx.compose.ui.geometry.CornerRadius(4 * density))
    }
}

/** Bats drifting slowly across the top, wings flapping gently. */
private fun DrawScope.bats(layout: Layout, t: Float, color: Color) {
    layout.bats.forEach { (x0, y, span, speed) ->
        val x = ((x0 + t * speed) % 1.2f - 0.1f) * size.width
        val cy = y * size.height + sin(t * 0.8f + x0 * 9f) * 10 * density
        val flap = 0.75f + 0.25f * sin(t * 4f + x0 * 7f)
        translate(x, cy) { bat(span * density, flap, color) }
    }
}

private fun DrawScope.bat(span: Float, flap: Float, color: Color) {
    val s = span / 2
    val lift = s * 0.45f * flap
    drawPath(
        Path().apply {
            moveTo(0f, -s * 0.12f)
            // Right wing: up to the tip, then a scalloped trailing edge back to the body.
            lineTo(s * 0.45f, -lift)
            lineTo(s, -lift * 0.6f)
            lineTo(s * 0.78f, s * 0.08f)
            lineTo(s * 0.58f, -s * 0.02f)
            lineTo(s * 0.38f, s * 0.14f)
            lineTo(s * 0.12f, s * 0.12f)
            lineTo(0f, s * 0.22f)
            // Left wing, mirrored.
            lineTo(-s * 0.12f, s * 0.12f)
            lineTo(-s * 0.38f, s * 0.14f)
            lineTo(-s * 0.58f, -s * 0.02f)
            lineTo(-s * 0.78f, s * 0.08f)
            lineTo(-s, -lift * 0.6f)
            lineTo(-s * 0.45f, -lift)
            close()
        },
        color,
    )
    // Ears.
    drawPath(
        Path().apply {
            moveTo(-s * 0.1f, -s * 0.1f)
            lineTo(-s * 0.07f, -s * 0.24f)
            lineTo(0f, -s * 0.12f)
            lineTo(s * 0.07f, -s * 0.24f)
            lineTo(s * 0.1f, -s * 0.1f)
            close()
        },
        color,
    )
}

/** MLK Day: a sun rising at the bottom edge with soft rays, slowly breathing. */
private fun DrawScope.dawn(t: Float, accent: Color) {
    val c = Offset(size.width / 2, size.height + size.height * 0.03f)
    val r = size.width * 0.11f
    val breathe = 0.85f + 0.15f * sin(t * 0.4f)
    for (i in 0 until 9) {
        val a = PI + (i + 0.5) * PI / 9
        val inner = r * 1.3f
        val outer = r * (2.6f + 0.2f * sin(t * 0.3f + i))
        val spread = 0.035
        drawPath(
            Path().apply {
                moveTo(c.x + inner * cos(a - spread).toFloat(), c.y + inner * sin(a - spread).toFloat())
                lineTo(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat())
                lineTo(c.x + inner * cos(a + spread).toFloat(), c.y + inner * sin(a + spread).toFloat())
                close()
            },
            accent.copy(alpha = 0.12f * breathe),
        )
    }
    // The sun as a glow (a flat disc of gold over navy reads as muddy brown).
    drawCircle(
        androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(accent.copy(alpha = 0.32f * breathe), accent.copy(alpha = 0.14f * breathe), accent.copy(alpha = 0f)),
            center = c,
            radius = r * 1.6f,
        ),
        r * 1.6f,
        c,
    )
}

/** Independence Day and New Year's Eve: a few slow, faint fireworks blooming and fading in the upper sky. */
private fun DrawScope.fireworks(t: Float, colors: List<Color>, strength: Float = 0.18f) {
    val bursts = listOf(
        floatArrayOf(0.16f, 0.22f, 0f),
        floatArrayOf(0.82f, 0.18f, 2.3f),
        floatArrayOf(0.62f, 0.36f, 4.1f),
        floatArrayOf(0.34f, 0.12f, 5.6f),
    )
    bursts.forEachIndexed { i, (fx, fy, offset) ->
        val life = ((t + offset) % 7f) / 7f // a burst every 7 s, staggered
        if (life > 0.75f) return@forEachIndexed // a pause between bursts
        val k = life / 0.75f
        val radius = (60 + 40 * (i % 2)) * density * (0.3f + 0.7f * k)
        val color = colors[i % colors.size].copy(alpha = strength * (1f - k))
        val c = Offset(fx * size.width, fy * size.height)
        for (ray in 0 until 12) {
            val a = ray * PI / 6 + i
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            drawLine(color, Offset(c.x + dx * radius * 0.45f, c.y + dy * radius * 0.45f), Offset(c.x + dx * radius, c.y + dy * radius), strokeWidth = 2 * density, cap = StrokeCap.Round)
            drawCircle(color, 2.4f * density, Offset(c.x + dx * radius * 1.08f, c.y + dy * radius * 1.08f))
        }
    }
}

/** Labor Day: gulls, a soft "v" each, gliding across the upper half. */
private fun DrawScope.gulls(layout: Layout, t: Float, color: Color) {
    layout.bats.forEach { (x0, y, span, speed) ->
        val x = ((x0 + t * speed) % 1.2f - 0.1f) * size.width
        val cy = y * size.height + sin(t * 0.6f + x0 * 9f) * 8 * density
        val s = span * 0.5f * density
        val dip = s * 0.25f * (0.8f + 0.2f * sin(t * 2f + x0 * 5f))
        val path = Path().apply {
            moveTo(x - s, cy - dip)
            quadraticTo(x - s * 0.45f, cy - dip * 1.6f, x, cy)
            quadraticTo(x + s * 0.45f, cy - dip * 1.6f, x + s, cy - dip)
        }
        drawPath(path, color, style = Stroke(width = 2.2f * density, cap = StrokeCap.Round))
    }
}

/** Indigenous Peoples' Day: two mountain ridges along the bottom. */
private fun DrawScope.landscape(faint: Color) {
    ridge(listOf(0f to 0.78f, 0.12f to 0.66f, 0.26f to 0.74f, 0.4f to 0.6f, 0.55f to 0.72f, 0.7f to 0.64f, 0.85f to 0.75f, 1f to 0.68f), faint.copy(alpha = 0.05f))
    ridge(listOf(0f to 0.86f, 0.18f to 0.78f, 0.33f to 0.85f, 0.5f to 0.76f, 0.64f to 0.84f, 0.8f to 0.79f, 1f to 0.87f), faint.copy(alpha = 0.08f))
}

private fun DrawScope.ridge(points: List<Pair<Float, Float>>, color: Color) {
    val path = Path().apply {
        moveTo(0f, size.height)
        points.forEach { (fx, fy) -> lineTo(fx * size.width, fy * size.height) }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color)
}

/** Thanksgiving: leaves drifting down, turning as they fall. */
private fun DrawScope.leaves(layout: Layout, t: Float, colors: List<Color>) {
    layout.leaves.forEachIndexed { i, (x, y0, len, speed) ->
        val y = ((y0 + t * speed) % 1.1f - 0.05f) * size.height
        val cx = x * size.width + sin(t * 0.5f + y0 * 7f) * 24 * density
        val l = len * density
        val color = colors[i % colors.size]
        rotate(degrees = sin(t * 0.7f + i) * 50f + i * 30f, pivot = Offset(cx, y)) {
            val leaf = Path().apply {
                moveTo(cx, y - l / 2)
                quadraticTo(cx + l * 0.42f, y, cx, y + l / 2)
                quadraticTo(cx - l * 0.42f, y, cx, y - l / 2)
                close()
            }
            drawPath(leaf, color)
            drawLine(color.copy(alpha = color.alpha * 1.4f), Offset(cx, y - l / 2), Offset(cx, y + l * 0.62f), strokeWidth = 1.2f * density)
        }
    }
}

/** Spring: a few small five-petal blossoms in the bottom corners, and petals drifting down. */
private fun DrawScope.blossoms(layout: Layout, t: Float, petal: Color, white: Color) {
    val spots = listOf(floatArrayOf(0.03f, 0.94f, 1f), floatArrayOf(0.085f, 0.975f, 0.7f), floatArrayOf(0.94f, 0.955f, 0.85f), floatArrayOf(0.985f, 0.9f, 0.65f))
    spots.forEach { (fx, fy, scale) ->
        val c = Offset(fx * size.width, fy * size.height)
        val r = 13 * density * scale
        rotate(degrees = t * 2f + fx * 90f, pivot = c) {
            for (i in 0 until 5) {
                val a = i * 2 * PI / 5
                drawCircle(petal, r * 0.62f, Offset(c.x + r * 0.6f * cos(a).toFloat(), c.y + r * 0.6f * sin(a).toFloat()))
            }
        }
        drawCircle(white, r * 0.28f, c)
    }
    layout.leaves.forEachIndexed { i, (x, y0, len, speed) ->
        val y = ((y0 + t * speed * 0.8f) % 1.1f - 0.05f) * size.height
        val cx = x * size.width + sin(t * 0.6f + y0 * 9f) * 30 * density
        val l = len * 0.55f * density
        rotate(degrees = t * 40f * (if (i % 2 == 0) 1f else -1f) + i * 25f, pivot = Offset(cx, y)) {
            drawOval(if (i % 3 == 0) white else petal, Offset(cx - l / 2, y - l * 0.32f), androidx.compose.ui.geometry.Size(l, l * 0.64f))
        }
    }
}

/** Summer: tall grass along the bottom, and fireflies wandering and glowing above it. */
private fun DrawScope.fireflies(layout: Layout, t: Float, glow: Color, grass: Color) {
    grass(t, grass)
    layout.flies.forEachIndexed { i, (x0, y0, phase, speed) ->
        val x = (x0 + sin(t * speed + phase) * 0.04f) * size.width
        val y = (0.45f + y0 * 0.45f + cos(t * speed * 1.3f + phase) * 0.03f) * size.height
        val pulse = (0.5f + 0.5f * sin(t * (0.8f + speed * 2f) + phase * 3f)).let { it * it }
        val c = Offset(x, y)
        drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(listOf(glow.copy(alpha = 0.35f * pulse), glow.copy(alpha = 0f)), center = c, radius = 16 * density),
            16 * density,
            c,
        )
        drawCircle(glow.copy(alpha = 0.75f * pulse), 2.4f * density, c)
    }
}
