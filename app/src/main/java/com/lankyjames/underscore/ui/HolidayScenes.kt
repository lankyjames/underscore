package com.lankyjames.underscore.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Scenes that say what a holiday is about: its people, its history, or the older seasonal
 * festival behind it. Same rules as HolidayShapes.kt. Figures are drawn in one solid mixed color
 * (not see-through), so overlapping limbs show no seams.
 */

private fun rnd(i: Int, salt: Float = 12.9898f): Float = (sin(i * salt + 1f) * 43758.547f).let { it - kotlin.math.floor(it) }

/** A few words in the wordmark's kind of serif, centred on [at]; none without a [measurer]. */
private fun DrawScope.words(measurer: TextMeasurer?, text: String, at: Offset, sp: Int, color: Color) {
    val layout = (measurer ?: return).measure(text, TextStyle(fontFamily = FontFamily.Serif, fontSize = sp.sp))
    drawText(layout, color, Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}

// People ----------------------------------------------------------------------------------------

/** One plain figure. [x] is a fraction of the width, [h] a height in dp. */
private class Figure(val x: Float, val h: Float, val dress: Boolean = false, val hat: Boolean = false)

private fun DrawScope.figure(feet: Offset, h: Float, color: Color, dress: Boolean, hat: Boolean, left: Offset?, right: Offset?, stride: Float = 0f) {
    fun at(x: Float, y: Float) = Offset(feet.x + x * h, feet.y - y * h)
    for (side in listOf(-1f, 1f)) {
        drawLine(color, at(side * 0.045f, 0.46f), at(side * (0.055f + stride), 0.02f), 0.075f * h, StrokeCap.Round)
        val hand = (if (side < 0) left else right) ?: at(side * 0.17f, 0.42f)
        drawLine(color, at(side * 0.1f, 0.75f), hand, 0.055f * h, StrokeCap.Round)
    }
    val hem = if (dress) 0.2f else 0.43f
    val hemHalf = if (dress) 0.15f else 0.09f
    val torso = Path().apply {
        moveTo(at(-0.12f, 0.75f).x, at(0f, 0.75f).y)
        quadraticTo(at(0f, 0.84f).x, at(0f, 0.84f).y, at(0.12f, 0.75f).x, at(0f, 0.75f).y)
        lineTo(at(hemHalf, hem).x, at(0f, hem).y)
        lineTo(at(-hemHalf, hem).x, at(0f, hem).y)
        close()
    }
    drawPath(torso, color)
    drawLine(color, at(0f, 0.76f), at(0f, 0.88f), 0.07f * h)
    drawOval(color, at(-0.074f, 0.985f), Size(0.148f * h, 0.17f * h))
    if (hat) { // a hard hat
        drawArc(color, 180f, 180f, true, at(-0.1f, 1.03f), Size(0.2f * h, 0.2f * h))
        drawLine(color, at(-0.13f, 0.93f), at(0.13f, 0.93f), 0.03f * h, StrokeCap.Round)
    }
}

/** People side by side, hand in hand. */
private fun DrawScope.together(people: List<Figure>, t: Float, ground: Float, color: Color) {
    fun feet(f: Figure) = Offset(f.x * size.width, ground)
    fun hold(a: Figure, b: Figure, i: Int) = Offset(
        (a.x + b.x) / 2 * size.width,
        ground - (minOf(a.h, b.h) * 0.46f + sin(t * 0.5f + i) * 1.2f) * density,
    )
    people.forEachIndexed { i, f ->
        figure(feet(f), f.h * density, color, f.dress, f.hat, people.getOrNull(i - 1)?.let { hold(it, f, i - 1) }, people.getOrNull(i + 1)?.let { hold(f, it, i) })
    }
}

// New Year's Eve --------------------------------------------------------------------------------

/** New Year's Eve: a clock tower over the skyline, showing the real time as it runs out on the year. */
internal fun DrawScope.clockTower(time: java.time.LocalTime, stone: Color, face: Color, hands: Color) {
    val w = 46 * density
    val x = size.width * 0.665f
    val top = size.height - 146 * density
    drawRect(stone, Offset(x - w / 2, top), Size(w, size.height - top))
    drawPath(Path().apply { moveTo(x - w * 0.58f, top); lineTo(x, top - 26 * density); lineTo(x + w * 0.58f, top); close() }, stone)
    val c = Offset(x, top + 28 * density)
    val r = 17 * density
    drawCircle(face, r, c)
    fun hand(turn: Float, length: Float, width: Float) {
        val a = turn * 2 * PI.toFloat() - PI.toFloat() / 2
        drawLine(hands, c, c + Offset(cos(a), sin(a)) * (r * length), width * density, StrokeCap.Round)
    }
    val minutes = time.minute + time.second / 60f
    hand((time.hour % 12 + minutes / 60f) / 12f, 0.52f, 2.6f)
    hand(minutes / 60f, 0.8f, 1.8f)
}

// Martin Luther King Jr. Day --------------------------------------------------------------------

/** Martin Luther King Jr. Day: people marching together, arm in arm, toward the light. */
internal fun DrawScope.march(t: Float, color: Color) {
    val n = 24
    val gap = 1.2f / n
    val ground = size.height * 0.99f
    fun x(i: Int) = ((i * gap + t * 0.004f) % 1.2f - 0.1f)
    fun h(i: Int) = 52f + 16f * rnd(i)
    fun hold(xa: Float, a: Int, b: Int) = Offset((xa + gap / 2) * size.width, ground - minOf(h(a), h(b)) * 0.5f * density)
    for (i in 0 until n) {
        val before = (i + n - 1) % n
        val after = (i + 1) % n
        val here = x(i)
        figure(
            Offset(here * size.width, ground - kotlin.math.abs(sin(t * 1.1f + i)) * density),
            h(i) * density, color, dress = i % 3 == 1, hat = false,
            left = hold(here - gap, before, i), right = hold(here, i, after),
            stride = 0.05f * sin(t * 1.1f + i),
        )
    }
}

// Valentine's Day -------------------------------------------------------------------------------

/** Valentine's Day: two birds choosing each other, the oldest link between the day and love. */
internal fun DrawScope.lovebirds(t: Float, one: Color, other: Color, branch: Color, heart: Color) {
    val y = size.height * 0.915f
    val bough = Path().apply {
        moveTo(size.width * 1.01f, y + 26 * density)
        cubicTo(size.width * 0.9f, y - 4 * density, size.width * 0.72f, y + 10 * density, size.width * 0.56f, y + 4 * density)
    }
    drawPath(bough, branch, style = Stroke(5 * density, cap = StrokeCap.Round))
    for ((fx, up) in listOf(0.6f to -1f, 0.66f to 1f, 0.87f to -1f, 0.92f to -1f)) {
        rotate(up * 35f, Offset(size.width * fx, y + 4 * density)) {
            drawOval(branch, Offset(size.width * fx, y - 2 * density), Size(26 * density, 11 * density))
        }
    }
    fun bird(x: Float, dir: Float, color: Color, phase: Float) {
        val s = 25 * density
        val nod = sin(t * 0.9f + phase) * 1.5f * density
        val c = Offset(x, y - s * 0.55f)
        val body = Path().apply {
            moveTo(c.x - dir * s * 1.35f, c.y + s * 0.55f) // tail
            quadraticTo(c.x - dir * s * 0.5f, c.y - s * 0.35f, c.x + dir * s * 0.15f, c.y - s * 0.6f)
            quadraticTo(c.x + dir * s * 0.85f, c.y - s * 0.1f, c.x + dir * s * 0.35f, c.y + s * 0.5f)
            quadraticTo(c.x - dir * s * 0.3f, c.y + s * 0.8f, c.x - dir * s * 1.35f, c.y + s * 0.55f)
            close()
        }
        drawPath(body, color)
        val head = Offset(c.x + dir * s * 0.38f, c.y - s * 0.62f + nod)
        drawCircle(color, s * 0.36f, head)
        drawPath(
            Path().apply {
                moveTo(head.x + dir * s * 0.3f, head.y - s * 0.1f)
                lineTo(head.x + dir * s * 0.58f, head.y + s * 0.04f)
                lineTo(head.x + dir * s * 0.3f, head.y + s * 0.14f)
                close()
            },
            color,
        )
        for (leg in listOf(-0.05f, 0.15f)) drawLine(color, Offset(c.x + dir * s * leg, c.y + s * 0.55f), Offset(c.x + dir * s * leg, y + 5 * density), 1.6f * density)
    }
    val mid = size.width * 0.76f
    bird(mid - 40 * density, 1f, one, 0f)
    bird(mid + 40 * density, -1f, other, 1.6f)
    val s = (15 + 1.5f * sin(t * 1.2f)) * density
    drawPath(heart(Offset(mid, y - 40 * density), s), heart)
}

// Ancient Ireland -------------------------------------------------------------------------------

/** Ancient Ireland: standing stones on a green hill, the tallest carved with Newgrange's triple spiral. */
internal fun DrawScope.standingStones(stone: Color, carving: Color, near: Color, far: Color) {
    hill(0.86f, 0.03f, 1.2f, 1.1f, far)
    val base = size.height * 0.955f
    val stones = listOf(0.34f to 52f, 0.42f to 66f, 0.51f to 58f, 0.635f to 112f, 0.80f to 74f, 0.88f to 60f, 0.955f to 68f)
    stones.forEachIndexed { i, (fx, h0) ->
        val h = h0 * density
        val w = h * (if (h0 > 100f) 0.6f else 0.42f)
        val x = fx * size.width
        val tilt = (rnd(i) - 0.5f) * 0.16f * h
        drawPath(
            Path().apply {
                moveTo(x - w / 2, base)
                quadraticTo(x - w * 0.62f + tilt * 0.5f, base - h * 0.5f, x - w * 0.36f + tilt, base - h * 0.93f)
                quadraticTo(x + tilt, base - h * (1.02f + 0.05f * rnd(i, 7f)), x + w * 0.34f + tilt, base - h * 0.86f)
                quadraticTo(x + w * 0.6f + tilt * 0.5f, base - h * 0.45f, x + w / 2, base)
                close()
            },
            stone,
        )
        if (h0 > 100f) {
            val c = Offset(x + tilt * 0.6f, base - h * 0.56f)
            val r = w * 0.2f
            for (k in 0 until 3) {
                val a = -PI.toFloat() / 2 + k * 2 * PI.toFloat() / 3
                val eye = c + Offset(cos(a), sin(a)) * (r * 1.12f)
                val spiral = Path().apply {
                    for (step in 0..70) {
                        val f = step / 70f
                        val turn = a + PI.toFloat() + f * 2.6f * 2 * PI.toFloat()
                        val p = eye + Offset(cos(turn), sin(turn)) * (r * (1f - f * 0.92f))
                        if (step == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                }
                drawPath(spiral, carving, style = Stroke(1.7f * density, cap = StrokeCap.Round))
            }
        }
    }
    hill(0.95f, 0.012f, 1.6f, 2.2f, near)
}

// Ostara ----------------------------------------------------------------------------------------

/** Ostara: the spring equinox, day and night in balance, as one disc half sun and half moon. */
internal fun DrawScope.equinox(t: Float, sun: Color, moon: Color) {
    val c = Offset(size.width * 0.8f, size.height * 0.755f)
    val r = 25 * density
    val glow = r * (3.4f + 0.2f * sin(t * 0.4f))
    drawArc(Brush.radialGradient(listOf(sun.copy(alpha = 0.3f), sun.copy(alpha = 0f)), c, glow), 90f, 180f, true, c - Offset(glow, glow), Size(glow * 2, glow * 2))
    drawArc(Brush.radialGradient(listOf(moon.copy(alpha = 0.2f), moon.copy(alpha = 0f)), c, glow), -90f, 180f, true, c - Offset(glow, glow), Size(glow * 2, glow * 2))
    drawArc(sun.copy(alpha = 0.72f), 90f, 180f, true, c - Offset(r, r), Size(r * 2, r * 2))
    drawArc(moon.copy(alpha = 0.5f), -90f, 180f, true, c - Offset(r, r), Size(r * 2, r * 2))
}

/** Ostara: a hare sitting up in the grass, an ear turning now and then. */
internal fun DrawScope.hare(t: Float, color: Color) {
    val s = 92 * density
    val x = size.width * 0.56f
    val y = size.height * 0.985f
    fun oval(cx: Float, cy: Float, w: Float, h: Float, turn: Float) {
        val c = Offset(x + cx * s, y - cy * s)
        rotate(turn, c) { drawOval(color, Offset(c.x - w * s / 2, c.y - h * s / 2), Size(w * s, h * s)) }
    }
    oval(0.12f, 0.24f, 0.52f, 0.46f, 0f) // haunch
    oval(-0.04f, 0.38f, 0.32f, 0.56f, 18f) // chest
    oval(-0.13f, 0.1f, 0.12f, 0.32f, 0f) // front legs
    oval(0.38f, 0.17f, 0.13f, 0.12f, 0f) // tail
    oval(-0.2f, 0.7f, 0.3f, 0.21f, 14f) // head
    val turn = 6f * sin(t * 0.7f) * (if (sin(t * 0.23f) > 0.3f) 1f else 0f)
    oval(-0.06f, 0.98f, 0.085f, 0.46f, 14f)
    oval(-0.14f + turn * 0.002f, 0.99f, 0.085f, 0.46f, -3f + turn)
}

// Memorial Day ----------------------------------------------------------------------------------

/** Memorial Day: rows of plain headstones, each with the small flag placed there for the day. */
internal fun DrawScope.remembrance(t: Float, stone: Color, pole: Color, flag: Color, stripe: Color) {
    for ((row, spec) in listOf(floatArrayOf(0.925f, 0.72f, 0.055f, 0.03f), floatArrayOf(1f, 1f, 0.078f, 0.05f)).withIndex()) {
        val (base, scale, step, first) = spec
        var x = first
        var i = 0
        while (x < 1f) {
            val w = 25 * scale * density
            val h = 42 * scale * density
            val left = x * size.width
            val bottom = base * size.height
            drawPath(
                Path().apply {
                    moveTo(left, bottom)
                    lineTo(left, bottom - h * 0.8f)
                    quadraticTo(left + w / 2, bottom - h * 1.2f, left + w, bottom - h * 0.8f)
                    lineTo(left + w, bottom)
                    close()
                },
                lerp(stone, pole, row * 0.12f),
            )
            x += step
            i++
            if (row == 0) continue // flags on the near row only, so it stays quiet
            val foot = Offset(left + w * 1.35f, bottom)
            val top = Offset(foot.x + 2 * scale * density, bottom - h * 1.3f)
            drawLine(pole, foot, top, 1.3f * scale * density)
            val fw = 17 * scale * density
            val fh = 11 * scale * density
            fun wave(f: Float) = sin(t * 0.8f + i * 0.6f - f * 3.5f) * 1.6f * density * f
            for (band in 0 until 5) {
                val y = top.y + fh * (band + 0.5f) / 5f
                val color = if (band % 2 == 0) flag else stripe
                val middle = Offset(top.x + fw / 2, y + wave(0.5f))
                drawLine(color, Offset(top.x, y), middle, fh / 5f + 0.4f)
                drawLine(color, middle, Offset(top.x + fw, y + wave(1f)), fh / 5f + 0.4f)
            }
        }
    }
}

// Juneteenth ------------------------------------------------------------------------------------

/**
 * Juneteenth: June 19, 1865, when word of freedom reached the last enslaved people in Texas. The
 * holiday flag's star (Texas, and freedom everywhere), its burst and its red horizon under a blue
 * sky; the chain lies broken on the ground, and birds fly up from the break.
 */
internal fun DrawScope.juneteenth(t: Float, measurer: TextMeasurer?, white: Color, red: Color, steel: Color, ground: Color) {
    val c = Offset(size.width * 0.7f, size.height * 0.765f)
    // The news spreading: the burst opens outward and fades, again and again.
    fun burst(r: Float) = Path().apply {
        for (k in 0 until 24) {
            val a = k * PI.toFloat() / 12 - PI.toFloat() / 2
            val p = c + Offset(cos(a), sin(a)) * (if (k % 2 == 0) r else r * 0.72f)
            if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }
    drawCircle(Brush.radialGradient(listOf(white.copy(alpha = 0.2f), white.copy(alpha = 0f)), c, 150 * density), 150 * density, c)
    for (k in 0 until 2) {
        val f = (t / 14f + k / 2f) % 1f
        drawPath(burst((46 + 210 * f) * density), white.copy(alpha = 0.22f * (1f - f) * minOf(1f, f * 8f)), style = Stroke(1.8f * density))
    }
    drawPath(burst(46 * density), white.copy(alpha = 0.62f), style = Stroke(2.4f * density))
    drawPath(star(c, 27 * density), lerp(ground, white, 0.86f))

    val r = size.width * 1.7f
    val top = size.height * 0.875f
    drawCircle(lerp(ground, red, 0.5f), r, Offset(c.x, top + r))
    fun horizon(x: Float) = top + (x - c.x) * (x - c.x) / (2 * r)

    // The chain, along the horizon from both sides, parted under the star.
    val link = 21 * density
    for (side in listOf(-1f, 1f)) {
        for (i in 0 until 9) {
            val x = c.x + side * (22 * density + link * 0.76f * (i + 0.5f))
            val p = Offset(x, horizon(x) + 9 * density)
            val color = lerp(ground, steel, 0.85f)
            rotate(if (i == 0) side * -24f else side * 3f, p) {
                when {
                    i == 0 -> drawArc(color, if (side < 0) 50f else 230f, 262f, false, Offset(p.x - link / 2, p.y - link * 0.29f), Size(link, link * 0.58f), style = Stroke(3 * density, cap = StrokeCap.Round))
                    i % 2 == 0 -> drawRoundRect(color, Offset(p.x - link / 2, p.y - link * 0.29f), Size(link, link * 0.58f), CornerRadius(link * 0.29f), style = Stroke(3 * density))
                    else -> drawLine(color, Offset(p.x - link * 0.4f, p.y), Offset(p.x + link * 0.4f, p.y), 3.4f * density, StrokeCap.Round)
                }
            }
        }
    }
    for (i in 0 until 6) {
        val f = (t / 26f + i / 6f) % 1f
        val dir = if (i % 2 == 0) 1f else -1f
        val x = c.x + dir * (14 * density + f * size.width * (0.16f + 0.05f * (i % 3))) - f * size.width * 0.06f
        val y = top - f * size.height * (0.62f + 0.07f * (i % 3))
        val s = (9 + 7 * f) * density
        val flap = s * 0.5f * sin(t * 3f + i * 2f)
        val wing = Path().apply {
            moveTo(x - s, y - flap)
            quadraticTo(x - s * 0.4f, y - s * 0.35f - flap * 0.4f, x, y)
            quadraticTo(x + s * 0.4f, y - s * 0.35f - flap * 0.4f, x + s, y - flap)
        }
        drawPath(wing, white.copy(alpha = 0.5f * minOf(1f, f * 6f) * (1f - f)), style = Stroke(2.1f * density, cap = StrokeCap.Round))
    }
    words(measurer, "June 19, 1865", Offset(c.x, size.height * 0.962f), 15, white.copy(alpha = 0.72f))
}

// Independence Day ------------------------------------------------------------------------------

/** Independence Day: thirteen stars in a ring, for the thirteen colonies that declared it, and the date. */
internal fun DrawScope.thirteen(t: Float, measurer: TextMeasurer?, color: Color) {
    val c = Offset(size.width * 0.66f, size.height * 0.83f)
    for (k in 0 until 13) {
        val a = k * 2 * PI.toFloat() / 13 - PI.toFloat() / 2 + t * 0.012f
        val shine = 0.42f + 0.14f * sin(t * 0.6f + k * 1.9f)
        drawPath(star(c + Offset(cos(a), sin(a)) * (64 * density), 8.5f * density), color.copy(alpha = shine))
    }
    words(measurer, "July 4", c - Offset(0f, 10 * density), 17, color.copy(alpha = 0.55f))
    words(measurer, "1776", c + Offset(0f, 12 * density), 17, color.copy(alpha = 0.55f))
}

// Labor Day -------------------------------------------------------------------------------------

/** Labor Day: working people standing together, the gears they turn, and what they won. */
internal fun DrawScope.labor(t: Float, measurer: TextMeasurer?, people: Color, gear: Color, gearDark: Color, text: Color) {
    gear(Offset(size.width * 0.895f, size.height * 0.88f), 60 * density, 16, t * 5f, gear)
    gear(Offset(size.width * 0.988f, size.height * 0.755f), 34 * density, 9, -t * 5f * 16 / 9 + 9f, gearDark)
    gear(Offset(size.width * 0.8f, size.height * 0.985f), 38 * density, 10, -t * 5f * 16 / 10 + 4f, gearDark)
    together(
        listOf(
            Figure(0.345f, 84f, hat = true), Figure(0.395f, 78f, dress = true), Figure(0.445f, 88f), Figure(0.495f, 80f, hat = true),
            Figure(0.545f, 82f, dress = true), Figure(0.595f, 90f, hat = true), Figure(0.645f, 79f), Figure(0.695f, 83f, dress = true),
        ),
        t, size.height * 0.995f, people,
    )
    words(measurer, "Eight hours for work, eight hours for rest, eight hours for what we will", Offset(size.width * 0.58f, size.height * 0.715f), 14, text)
}

private fun DrawScope.gear(c: Offset, r: Float, teeth: Int, degrees: Float, color: Color) {
    val path = Path().apply {
        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        for (k in 0 until teeth) {
            val step = 2 * PI.toFloat() / teeth
            val a = k * step + degrees * PI.toFloat() / 180f
            for ((da, f) in listOf(-0.30f to 0.84f, -0.19f to 1f, 0.19f to 1f, 0.30f to 0.84f)) {
                val p = c + Offset(cos(a + da * step), sin(a + da * step)) * (r * f)
                if (k == 0 && da == -0.30f) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
        }
        close()
        addOval(Rect(c, r * 0.6f))
    }
    drawPath(path, color)
    for (k in 0 until 3) {
        val a = k * PI.toFloat() / 3 + degrees * PI.toFloat() / 180f
        val d = Offset(cos(a), sin(a)) * (r * 0.64f)
        drawLine(color, c - d, c + d, r * 0.11f)
    }
    drawCircle(color, r * 0.2f, c)
}

// Indigenous Peoples' Day -----------------------------------------------------------------------

/**
 * The names some of the Indigenous nations of what is now the United States have for themselves, in
 * their own languages (each spelling checked). Many mean "the people".
 */
private val Nations = listOf(
    "Diné", "Haudenosaunee", "Lakȟóta", "Tsalagi", "Lingít", "Chahta", "Anishinaabe", "Apsáalooke", "Kānaka Maoli",
    "Nʉmʉnʉʉ", "Lenape", "A:shiwi", "Iñupiat", "Mvskoke", "Nimíipuu", "Wampanoag", "Tohono O’odham", "Hoocąk",
    "Niitsítapi", "Hopi", "Kanien’kehá:ka", "Newe", "Séliš", "Dakȟóta", "Bodéwadmi", "Yup’ik", "Tsétsėhéstȧhese",
)

/** Indigenous Peoples' Day: generations hand in hand on their land, and the nations' own names above them. */
internal fun DrawScope.peoples(t: Float, measurer: TextMeasurer?, people: Color, name: Color) {
    val slots = listOf(0.41f to 0.715f, 0.85f to 0.735f, 0.36f to 0.1f, 0.63f to 0.705f)
    val turn = 16f
    slots.forEachIndexed { i, (fx, fy) ->
        val clock = t / turn + 0.5f + i / slots.size.toFloat()
        val f = clock % 1f
        val strength = (minOf(f, 1f - f) * 4.5f).coerceAtMost(1f)
        val which = (clock.toInt() * slots.size + i) % Nations.size
        words(measurer, Nations[which], Offset(fx * size.width, fy * size.height), 21, name.copy(alpha = name.alpha * strength))
    }
    together(
        listOf(
            Figure(0.36f, 72f), Figure(0.41f, 78f, dress = true), Figure(0.455f, 48f), Figure(0.50f, 82f), Figure(0.55f, 74f, dress = true),
            Figure(0.595f, 56f, dress = true), Figure(0.64f, 80f), Figure(0.69f, 70f, dress = true), Figure(0.735f, 44f), Figure(0.78f, 76f),
            Figure(0.83f, 79f, dress = true), Figure(0.88f, 83f), Figure(0.925f, 52f, dress = true), Figure(0.97f, 73f),
        ),
        t, size.height * 0.995f, people,
    )
}

// Samhain and Yule ------------------------------------------------------------------------------

/** Flames about [s] tall over [base], a glow around them, sparks going up. */
private fun DrawScope.flames(t: Float, base: Offset, s: Float, hot: Color, deep: Color, ground: Color) {
    val heart = base - Offset(0f, s * 0.4f)
    val reach = s * (2.6f + 0.12f * sin(t * 2.1f) + 0.08f * sin(t * 3.7f))
    drawCircle(Brush.radialGradient(0f to hot.copy(alpha = 0.34f), 0.35f to deep.copy(alpha = 0.17f), 1f to deep.copy(alpha = 0f), center = heart, radius = reach), reach, heart)
    // Across, height, width, phase: big soft tongues first, small bright ones over them.
    val tongues = listOf(
        floatArrayOf(-0.3f, 0.62f, 0.36f, 0f), floatArrayOf(0.28f, 0.7f, 0.36f, 1.7f), floatArrayOf(0f, 1f, 0.52f, 3.1f),
        floatArrayOf(-0.16f, 0.46f, 0.24f, 4.4f), floatArrayOf(0.15f, 0.52f, 0.24f, 5.2f), floatArrayOf(0f, 0.62f, 0.28f, 0.8f),
    )
    tongues.forEachIndexed { i, (dx, h, w, phase) ->
        val height = s * h * (0.9f + 0.1f * sin(t * 2.6f + phase * 2))
        val x = base.x + dx * s
        val tip = Offset(x + s * 0.09f * sin(t * 1.9f + phase), base.y - height)
        drawPath(
            Path().apply {
                moveTo(x, base.y)
                cubicTo(x - w * s * 0.75f, base.y - height * 0.2f, x - w * s * 0.25f, base.y - height * 0.6f, tip.x, tip.y)
                cubicTo(x + w * s * 0.3f, base.y - height * 0.6f, x + w * s * 0.75f, base.y - height * 0.2f, x, base.y)
                close()
            },
            if (i < 3) lerp(ground, deep, 0.62f) else lerp(ground, hot, 0.82f),
        )
    }
    for (i in 0 until 10) {
        val f = (t * (0.07f + 0.05f * rnd(i)) + rnd(i, 5f)) % 1f
        val x = base.x + (rnd(i, 3f) - 0.5f) * s * (0.7f + f) + sin(t * 0.9f + i) * s * 0.12f
        drawCircle(hot.copy(alpha = 0.7f * (1f - f)), (1.1f + rnd(i, 9f)) * density, Offset(x, base.y - s * (0.6f + 2.3f * f)))
    }
}

/** Samhain: a bonfire at the end of the harvest, the living around it, and those who came before, close by for a night. */
internal fun DrawScope.samhain(t: Float, hot: Color, deep: Color, moon: Color, ground: Color) {
    val m = Offset(size.width * 0.9f, size.height * 0.735f)
    drawCircle(Brush.radialGradient(listOf(moon.copy(alpha = 0.24f), moon.copy(alpha = 0f)), m, 92 * density), 92 * density, m)
    drawCircle(lerp(ground, moon, 0.62f), 21 * density, m)
    // The ancestors: taller, faint, coming and going.
    listOf(0.445f, 0.505f, 0.76f, 0.82f).forEachIndexed { i, x ->
        val near = 0.05f + 0.06f * (0.5f + 0.5f * sin(t * 0.25f + i * 1.7f))
        figure(Offset(x * size.width, size.height * 0.93f), 106 * density, lerp(ground, moon, near), dress = i % 2 == 0, hat = false, left = null, right = null)
    }
    hill(0.935f, 0.01f, 0.8f, 0.9f, lerp(ground, moon, 0.08f))
    val base = Offset(size.width * 0.635f, size.height * 0.965f)
    flames(t, base, 86 * density, hot, deep, ground)
    val wood = lerp(ground, moon, 0.2f)
    for (d in listOf(-1f, 1f)) drawLine(wood, base + Offset(-d * 38 * density, 9 * density), base + Offset(d * 34 * density, -7 * density), 9 * density, StrokeCap.Round)
    val living = lerp(ground, moon, 0.24f)
    for ((x, h, dress) in listOf(Triple(0.535f, 72f, false), Triple(0.485f, 66f, true), Triple(0.735f, 74f, true), Triple(0.785f, 48f, false))) {
        figure(Offset(x * size.width, size.height * 0.99f), h * density, living, dress, hat = false, left = null, right = null)
    }
}

/** Yule: the longest night. The sun waits low behind the evergreens, about to turn back. */
internal fun DrawScope.solsticeSun(t: Float, sun: Color) {
    val c = Offset(size.width * 0.46f, size.height * 0.99f)
    val r = size.width * (0.2f + 0.006f * sin(t * 0.3f))
    drawCircle(Brush.radialGradient(0f to sun.copy(alpha = 0.4f), 0.3f to sun.copy(alpha = 0.17f), 1f to sun.copy(alpha = 0f), center = c, radius = r), r, c)
}

/** Yule: the log burning through it. */
internal fun DrawScope.yuleLog(t: Float, hot: Color, deep: Color, bark: Color, ground: Color) {
    val c = Offset(size.width * 0.79f, size.height * 0.945f)
    val w = 172 * density
    val h = 34 * density
    flames(t, c - Offset(0f, h * 0.25f), 68 * density, hot, deep, ground)
    val wood = lerp(ground, bark, 0.3f)
    drawRoundRect(wood, c - Offset(w / 2, h / 2), Size(w, h), CornerRadius(h / 2))
    for (k in 0 until 3) {
        val y = c.y - h * 0.22f + k * h * 0.22f
        drawLine(lerp(ground, bark, 0.18f), Offset(c.x - w * (0.4f - 0.07f * k), y), Offset(c.x + w * (0.22f + 0.05f * k), y), 1.8f * density, StrokeCap.Round)
    }
    val end = Offset(c.x + w / 2 - h * 0.34f, c.y)
    drawOval(lerp(ground, bark, 0.5f), end - Offset(h * 0.34f, h / 2), Size(h * 0.68f, h))
    drawOval(wood, end - Offset(h * 0.2f, h * 0.3f), Size(h * 0.4f, h * 0.6f), style = Stroke(1.5f * density))
    drawLine(lerp(ground, hot, 0.6f + 0.15f * sin(t * 1.3f)), Offset(c.x - w * 0.27f, c.y - h * 0.42f), Offset(c.x + w * 0.2f, c.y - h * 0.42f), 3 * density, StrokeCap.Round)
}

// Veterans Day ----------------------------------------------------------------------------------

/** Veterans Day: thanks to everyone who served; six stars, for the six branches. */
internal fun DrawScope.thanks(t: Float, measurer: TextMeasurer?, color: Color) {
    val x = size.width * 0.66f
    words(measurer, "Thank you to all who served", Offset(x, size.height * 0.725f), 21, color.copy(alpha = 0.62f))
    for (k in 0 until 6) {
        val shine = 0.42f + 0.12f * sin(t * 0.5f + k * 1.1f)
        drawPath(star(Offset(x + (k - 2.5f) * 34 * density, size.height * 0.795f), 10 * density), color.copy(alpha = shine))
    }
}

// Thanksgiving ----------------------------------------------------------------------------------

/** Thanksgiving: everyone around one long table, the harvest on it. */
internal fun DrawScope.sharedTable(t: Float, people: Color, wood: Color, cloth: Color, hot: Color, food: List<Color>) {
    val seats = listOf(100f, 92f, 78f, 102f, 95f, 74f, 98f, 90f)
    seats.forEachIndexed { i, h ->
        figure(Offset(size.width * (0.375f + i * 0.076f), size.height * 0.995f + sin(t * 0.5f + i * 2) * 0.8f * density), h * density, people, dress = i % 3 == 1, hat = false, left = null, right = null)
    }
    val top = size.height * 0.918f
    val left = size.width * 0.33f
    val right = size.width * 0.95f
    for (k in 0 until 7) { // dishes, bowls, and candles
        val x = left + (right - left) * (k + 0.7f) / 7.4f
        if (k % 3 == 1) {
            val tip = Offset(x, top - 27 * density)
            drawLine(cloth, Offset(x, top), Offset(x, top - 19 * density), 4 * density)
            val glow = (34 + 2 * sin(t * 2.3f + k)) * density
            drawCircle(Brush.radialGradient(listOf(hot.copy(alpha = 0.34f), hot.copy(alpha = 0f)), tip, glow), glow, tip)
            drawPath(
                Path().apply {
                    moveTo(tip.x + sin(t * 1.7f + k) * density, tip.y - 7 * density)
                    quadraticTo(tip.x + 6 * density, tip.y + 4 * density, tip.x, tip.y + 7 * density)
                    quadraticTo(tip.x - 6 * density, tip.y + 4 * density, tip.x, tip.y - 7 * density)
                },
                hot.copy(alpha = 0.85f),
            )
        } else {
            val color = food[k % food.size]
            for (b in -1..1) drawCircle(color, (8 - kotlin.math.abs(b)) * density, Offset(x + b * 9 * density, top - 9 * density))
            drawArc(cloth, 0f, 180f, true, Offset(x - 20 * density, top - 15 * density), Size(40 * density, 28 * density))
        }
    }
    drawRect(wood, Offset(left, top), Size(right - left, 9 * density))
    drawRect(lerp(wood, people, 0.25f), Offset(left + 12 * density, top + 9 * density), Size(right - left - 24 * density, 17 * density))
    for (x in listOf(left + 22 * density, right - 30 * density)) drawRect(wood, Offset(x, top + 9 * density), Size(8 * density, size.height - top))
}
