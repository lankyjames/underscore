package com.lankyjames.underscore.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * More shapes for HolidayBackdrop, by calendar order from New Year's Eve. Same rules as the rest:
 * faint, low detail, slow, and drawn from the theme's own colors.
 */

/** New Year's Eve: a city along the bottom edge, its lit windows slowly going on and off. */
internal fun DrawScope.skyline(layout: Layout, t: Float, building: Color, window: Color) {
    val step = size.width / layout.towers.size
    layout.towers.forEachIndexed { i, (h, w, seed) ->
        val towerH = h * 150 * density
        val towerW = step * w
        val left = step * (i + 0.5f) - towerW / 2
        val top = size.height - towerH
        drawRect(building, Offset(left, top), Size(towerW, towerH))
        if (i % 5 == 2) drawRect(building, Offset(left + towerW / 2 - density, top - 22 * density), Size(2 * density, 22 * density))
        val pane = 4 * density
        val gap = 11 * density
        val cols = ((towerW - gap) / gap).toInt()
        val rows = ((towerH - gap) / gap).toInt()
        for (r in 0 until rows) for (c in 0 until cols) {
            val hash = (sin((r * 7.13f + c * 3.71f + 1f) * (seed + 1f) * 12.9898f) * 43758.547f).let { it - kotlin.math.floor(it) }
            if (hash > 0.34f) continue
            val glow = 0.6f + 0.4f * sin(t * (0.15f + hash) + hash * 90f)
            drawRect(window.copy(alpha = window.alpha * glow), Offset(left + gap * (c + 0.75f), top + gap * (r + 0.8f)), Size(pane, pane))
        }
    }
}

/** Paper confetti tumbling down, with a curl of streamer now and then. */
internal fun DrawScope.confetti(layout: Layout, t: Float, colors: List<Color>, count: Int) {
    layout.confetti.take(count).forEachIndexed { i, (x, y0, len, speed) ->
        val y = ((y0 + t * speed) % 1.1f - 0.05f) * size.height
        val cx = x * size.width + sin(t * 0.5f + y0 * 9f) * 22 * density
        val l = len * density
        val color = colors[i % colors.size]
        rotate(degrees = t * 24f * (if (i % 2 == 0) 1f else -1f) + i * 37f, pivot = Offset(cx, y)) {
            if (i % 6 == 5) {
                val curl = Path().apply {
                    moveTo(cx - l * 1.6f, y)
                    for (k in 0 until 4) {
                        val x0 = cx - l * 1.6f + k * l * 0.8f
                        quadraticTo(x0 + l * 0.4f, y + (if (k % 2 == 0) -l * 0.7f else l * 0.7f), x0 + l * 0.8f, y)
                    }
                }
                drawPath(curl, color, style = Stroke(1.8f * density, cap = StrokeCap.Round))
            } else {
                // Turning over as it falls: its width narrows to an edge and opens again.
                val w = l * (0.15f + 0.85f * kotlin.math.abs(cos(t * 1.3f + i)))
                drawRect(color, Offset(cx - w / 2, y - l * 0.3f), Size(w, l * 0.6f))
            }
        }
    }
}

/** New Year's Day: the first sunrise, low behind two snowy hills. */
internal fun DrawScope.firstLight(t: Float, sun: Color, ground: Color, snow: Color, withSun: Boolean) {
    if (withSun) {
        val c = Offset(size.width * 0.72f, size.height * 0.88f)
        val breathe = 0.88f + 0.12f * sin(t * 0.35f)
        val r = size.width * 0.27f
        drawCircle(
            Brush.radialGradient(
                0f to sun.copy(alpha = 0.42f * breathe),
                0.22f to sun.copy(alpha = 0.24f * breathe),
                1f to sun.copy(alpha = 0f),
                center = c,
                radius = r,
            ),
            r,
            c,
        )
        drawCircle(sun.copy(alpha = 0.34f * breathe), 34 * density, c)
    }
    // Solid, not see-through, so the sun sits behind them.
    hill(0.87f, 0.030f, 1.3f, 0.4f, lerp(ground, snow, 0.07f))
    hill(0.93f, 0.028f, 1.7f, 2.6f, lerp(ground, snow, 0.12f))
}

/** A smooth hill across the whole width: [level] and [height] are fractions of the screen's height. */
private fun DrawScope.hill(level: Float, height: Float, crests: Float, phase: Float, color: Color) {
    val path = Path().apply {
        moveTo(0f, size.height)
        for (i in 0..48) {
            val f = i / 48f
            val y = level + height * sin(f * crests * 2 * PI.toFloat() + phase) + height * 0.35f * sin(f * crests * 5f + phase * 2)
            lineTo(f * size.width, y * size.height)
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color)
}

/** A heart with its point at [tip], [s] tall, opening upward. */
private fun heart(tip: Offset, s: Float): Path = Path().apply {
    moveTo(tip.x, tip.y)
    cubicTo(tip.x - s * 0.95f, tip.y - s * 0.55f, tip.x - s * 0.5f, tip.y - s * 1.2f, tip.x, tip.y - s * 0.72f)
    cubicTo(tip.x + s * 0.5f, tip.y - s * 1.2f, tip.x + s * 0.95f, tip.y - s * 0.55f, tip.x, tip.y)
    close()
}

/** Valentine's Day: hearts floating up like paper lanterns, rocking a little. */
internal fun DrawScope.hearts(layout: Layout, t: Float, fill: Color, line: Color) {
    layout.leaves.forEachIndexed { i, (x, y0, len, speed) ->
        val y = (1.06f - (y0 + t * speed) % 1.14f) * size.height
        val cx = x * size.width + sin(t * 0.45f + y0 * 8f) * 20 * density
        val s = len * 1.25f * density
        rotate(degrees = sin(t * 0.6f + i) * 14f, pivot = Offset(cx, y)) {
            val path = heart(Offset(cx, y + s / 2), s)
            if (i % 3 == 0) drawPath(path, line, style = Stroke(1.8f * density)) else drawPath(path, fill)
        }
    }
}

/** St. Patrick's Day: a patch of clover along the bottom, one of them with four leaves. */
internal fun DrawScope.clover(t: Float, leaf: Color, lucky: Color) {
    val count = 34
    for (i in 0 until count) {
        val rnd = (sin(i * 12.9898f) * 43758.547f).let { it - kotlin.math.floor(it) }
        val isLucky = i == 25
        val x = (i + 0.5f + (rnd - 0.5f) * 0.6f) / count * size.width
        val h = (if (isLucky) 74f else 18f + 46f * rnd) * density
        val head = Offset(x + sin(t * 0.5f + i * 0.8f) * 4 * density, size.height - h)
        val s = (if (isLucky) 15f else 9f + 5f * rnd) * density
        val color = if (isLucky) lucky else leaf
        val stem = Path().apply {
            moveTo(x, size.height)
            quadraticTo(x, size.height - h * 0.5f, head.x, head.y)
        }
        drawPath(stem, color.copy(alpha = color.alpha * 0.7f), style = Stroke(1.8f * density, cap = StrokeCap.Round))
        val leaves = if (isLucky) 4 else 3
        for (k in 0 until leaves) {
            rotate(degrees = k * 360f / leaves + (if (isLucky) 45f else 0f) + sin(t * 0.4f + i) * 5f, pivot = head) {
                drawPath(heart(Offset(head.x, head.y - s * 0.08f), s), color)
            }
        }
    }
}

/** Tall grass along the bottom edge, swaying. */
internal fun DrawScope.grass(t: Float, color: Color) {
    val blades = 70
    for (i in 0 until blades) {
        val f = (i + 0.5f) / blades
        val x = f * size.width
        val h = (40 + 50 * kotlin.math.abs((sin(i * 12.9898f) * 43758.547f) % 1f)) * density
        val sway = sin(t * 0.5f + i * 0.7f) * 6 * density
        drawPath(
            Path().apply {
                moveTo(x - 3 * density, size.height)
                quadraticTo(x, size.height - h * 0.5f, x + sway, size.height - h)
                quadraticTo(x + 1 * density, size.height - h * 0.5f, x + 3 * density, size.height)
                close()
            },
            color,
        )
    }
}

/** Easter: painted eggs tucked into the grass. */
internal fun DrawScope.eggs(colors: List<Color>, paint: Color) {
    val spots = listOf(
        floatArrayOf(0.05f, 1f, -12f), floatArrayOf(0.105f, 0.78f, 9f), floatArrayOf(0.44f, 0.7f, -7f),
        floatArrayOf(0.66f, 0.86f, 8f), floatArrayOf(0.88f, 1.05f, -6f), floatArrayOf(0.945f, 0.8f, 13f),
    )
    spots.forEachIndexed { i, (fx, scale, tilt) ->
        val h = 58 * scale * density
        val w = h * 0.74f
        val c = Offset(fx * size.width, size.height - h * 0.42f)
        rotate(tilt, pivot = c) {
            val egg = Path().apply {
                moveTo(c.x, c.y - h / 2)
                cubicTo(c.x + w * 0.42f, c.y - h / 2, c.x + w * 0.62f, c.y + h * 0.42f, c.x, c.y + h / 2)
                cubicTo(c.x - w * 0.62f, c.y + h * 0.42f, c.x - w * 0.42f, c.y - h / 2, c.x, c.y - h / 2)
                close()
            }
            drawPath(egg, colors[i % colors.size])
            clipPath(egg) {
                when (i % 3) {
                    0 -> for (k in 0..1) { // two bands
                        drawRect(paint, Offset(c.x - w, c.y - h * 0.2f + k * h * 0.24f), Size(w * 2, h * 0.09f))
                    }
                    1 -> { // a zigzag
                        val zig = Path().apply {
                            moveTo(c.x - w * 0.6f, c.y)
                            for (k in 1..8) lineTo(c.x - w * 0.6f + k * w * 0.15f, c.y + (if (k % 2 == 0) 0f else -h * 0.12f))
                        }
                        drawPath(zig, paint, style = Stroke(3 * density))
                    }
                    else -> for (k in 0 until 7) { // dots
                        drawCircle(paint, h * 0.045f, Offset(c.x + (k % 3 - 1) * w * 0.26f + (k / 3 % 2) * w * 0.13f, c.y - h * 0.2f + k / 3 * h * 0.2f))
                    }
                }
            }
        }
    }
}

/** Easter: a few butterflies wandering across, wings opening and closing. */
internal fun DrawScope.butterflies(layout: Layout, t: Float, colors: List<Color>) {
    layout.bats.forEachIndexed { i, (x0, y0, span, speed) ->
        val x = ((x0 + t * speed) % 1.2f - 0.1f) * size.width
        val y = (y0 + 0.28f) * size.height + sin(t * 0.9f + x0 * 9f) * 18 * density
        val s = span * 0.34f * density
        val open = 0.35f + 0.65f * kotlin.math.abs(sin(t * 2.2f + i))
        translate(x, y) {
            rotate(18f + sin(t * 0.7f + i) * 10f, pivot = Offset.Zero) {
                scale(open, 1f, pivot = Offset.Zero) { drawPath(wings(s), colors[i % colors.size]) }
                drawLine(colors[i % colors.size], Offset(0f, -s * 0.55f), Offset(0f, s * 0.6f), 1.8f * density, StrokeCap.Round)
            }
        }
    }
}

/** Both pairs of wings as one outline, so no seams show through. */
private fun wings(s: Float): Path = Path().apply {
    for (side in listOf(-1f, 1f)) {
        moveTo(side * s * 0.05f, -s * 0.1f)
        cubicTo(side * s * 0.3f, -s * 1.05f, side * s * 1.35f, -s * 1.1f, side * s * 1.15f, -s * 0.35f)
        cubicTo(side * s * 1.05f, s * 0.05f, side * s * 0.75f, s * 0.08f, side * s * 0.6f, s * 0.1f)
        cubicTo(side * s * 1.05f, s * 0.3f, side * s * 0.8f, s * 0.95f, side * s * 0.45f, s * 0.8f)
        cubicTo(side * s * 0.2f, s * 0.68f, side * s * 0.1f, s * 0.35f, side * s * 0.05f, s * 0.15f)
        close()
    }
}

/** Earth Day: the planet's edge from space, turning slowly under a thin glowing sky. */
internal fun DrawScope.planet(t: Float, air: Color, land: Color, cloud: Color, space: Color) {
    val r = size.width * 0.9f
    val c = Offset(size.width / 2, size.height * 0.83f + r)
    val halo = r + 90 * density
    drawCircle(
        Brush.radialGradient(
            0f to air.copy(alpha = 0f),
            r / halo - 0.001f to air.copy(alpha = 0f),
            r / halo to air.copy(alpha = 0.34f),
            (r + 14 * density) / halo to air.copy(alpha = 0.14f),
            1f to air.copy(alpha = 0f),
            center = c,
            radius = halo,
        ),
        halo,
        c,
    )
    val disc = Path().apply { addOval(Rect(c, r)) }
    drawPath(disc, lerp(space, air, 0.13f))
    clipPath(disc) {
        // Land and cloud ride around with the planet: about 0.25 degrees a second.
        rotate(t * 0.25f, pivot = c) {
            for (i in 0 until 24) {
                rotate(i * 15f, pivot = c) {
                    val rnd = (sin(i * 78.233f) * 43758.547f).let { it - kotlin.math.floor(it) }
                    val at = Offset(c.x, c.y - r * (0.975f - 0.05f * rnd))
                    drawPath(coast(at, (70 + 60 * rnd) * density, (20 + 14 * rnd) * density, rnd * 6.3f), land)
                }
            }
        }
        rotate(t * 0.4f, pivot = c) {
            for (i in 0 until 20) {
                val rnd = (sin(i * 39.425f) * 43758.547f).let { it - kotlin.math.floor(it) }
                val cr = r * (0.99f - 0.06f * rnd)
                drawArc(cloud, i * 18f, 5f + 6f * rnd, false, Offset(c.x - cr, c.y - cr), Size(cr * 2, cr * 2), style = Stroke((4 + 5 * rnd) * density, cap = StrokeCap.Round))
            }
        }
    }
}

/** A land mass: one wavy outline, [w] by [h] from its middle. */
private fun coast(c: Offset, w: Float, h: Float, seed: Float): Path = Path().apply {
    for (k in 0..36) {
        val a = k / 36f * 2 * PI.toFloat()
        val wobble = 1f + 0.22f * sin(a * 2 + seed) + 0.16f * sin(a * 3 + seed * 2.3f) + 0.09f * sin(a * 7 + seed * 4f)
        val x = c.x + w * wobble * cos(a)
        val y = c.y + h * wobble * sin(a)
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Memorial Day: a field of poppies, barely moving. */
internal fun DrawScope.poppies(t: Float, petal: Color, stem: Color, heart: Color) {
    val count = 26
    for (i in 0 until count) {
        val rnd = (sin(i * 12.9898f) * 43758.547f).let { it - kotlin.math.floor(it) }
        val x = (i + 0.5f + (rnd - 0.5f) * 0.7f) / count * size.width
        val h = (30 + 66 * rnd) * density
        val head = Offset(x + sin(t * 0.35f + i * 0.5f) * 6 * density, size.height - h)
        val r = (8 + 5 * ((rnd * 7f) % 1f)) * density
        val path = Path().apply {
            moveTo(x, size.height)
            quadraticTo(x, size.height - h * 0.55f, head.x, head.y)
        }
        drawPath(path, stem, style = Stroke(1.8f * density, cap = StrokeCap.Round))
        // One outline for the four petals: overlapping see-through circles would show their seams.
        val petals = Path().apply {
            for (k in 0 until 4) {
                val a = k * PI / 2 + 0.6 + rnd
                addOval(Rect(Offset(head.x + r * 0.5f * cos(a).toFloat(), head.y + r * 0.42f * sin(a).toFloat()), r * 0.72f))
            }
        }
        drawPath(petals, petal)
        drawCircle(heart, r * 0.3f, head)
    }
}

/** Juneteenth: a bright star over a new horizon, its burst slowly opening. */
internal fun DrawScope.newStar(t: Float, star: Color, ground: Color, faint: Color) {
    val r = size.width * 0.95f
    drawCircle(lerp(ground, faint, 0.09f), r, Offset(size.width / 2, size.height * 0.9f + r))
    val c = Offset(size.width * 0.72f, size.height * 0.8f)
    val breathe = 0.85f + 0.15f * sin(t * 0.5f)
    drawCircle(Brush.radialGradient(listOf(star.copy(alpha = 0.26f * breathe), star.copy(alpha = 0f)), c, 130 * density), 130 * density, c)
    for (i in 0 until 12) {
        val a = i * PI / 6 - PI / 2 + PI / 12
        val reach = (if (i % 2 == 0) 74 else 58) * density * (0.94f + 0.06f * sin(t * 0.6f + i))
        val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(star.copy(alpha = 0.26f * breathe), c + dir * (38 * density), c + dir * reach, 2.6f * density, StrokeCap.Round)
    }
    drawPath(star(c, 25 * density), star.copy(alpha = 0.5f * breathe))
}

/** Veterans Day: broad stripes along the bottom, rolling like cloth in a light wind. */
internal fun DrawScope.stripes(t: Float, a: Color, b: Color) {
    val band = 17 * density
    for (row in 0 until 6) {
        val base = size.height - band * (row - 0.2f)
        val path = Path()
        for (i in 0..60) {
            val f = i / 60f
            val y = base - (6 + 14 * f) * density * sin(f * 7.5f - t * 0.45f) - 10 * density * sin(f * 2.6f - t * 0.2f)
            if (i == 0) path.moveTo(-band, y) else path.lineTo(f * (size.width + band), y)
        }
        drawPath(path, if (row % 2 == 0) a else b, style = Stroke(band * 0.86f))
    }
}
