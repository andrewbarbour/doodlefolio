package com.boox.day.editor.tools

import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Fountain pen's nibs (Dec 2026). Each writes in its own way, not only wider or narrower:
 * [scale]: how wide it writes at the tool's width, which is the Medium's. [thin]: how narrow a line
 * along the nib's edge is, against one across it. [angle]: the edge's slope in degrees, rising to
 * the right as a right-handed writer holds it. [down]: how much a stroke down the page gains and one
 * up it loses. [press] and [speed]: how much pressure and speed count.
 */
enum class FountainNib(
    val label: String, val short: String, val scale: Float,
    internal val thin: Float, internal val angle: Float,
    internal val down: Float, internal val press: Float, internal val speed: Float,
) {
    EXTRA_FINE("Extra Fine", "EF", 0.50f, thin = 0.92f, angle = 35f, down = 0.05f, press = 0.12f, speed = 0.05f),
    FINE("Fine", "F", 0.72f, thin = 0.82f, angle = 35f, down = 0.09f, press = 0.18f, speed = 0.07f),
    MEDIUM("Medium", "M", 1.00f, thin = 0.68f, angle = 35f, down = 0.13f, press = 0.24f, speed = 0.10f),
    BROAD("Broad", "B", 1.50f, thin = 0.58f, angle = 35f, down = 0.15f, press = 0.30f, speed = 0.13f),
    STUB("Stub / Italic", "Stub", 1.60f, thin = 0.24f, angle = 20f, down = 0.06f, press = 0.14f, speed = 0.07f);

    companion object {
        fun of(name: String?): FountainNib = entries.find { it.name == name } ?: MEDIUM
    }
}

/** The nib in the pen and how much its line varies: 0 hardly at all, 0.5 as the nib does, 1 twice that. */
data class NibUse(val nib: FountainNib = FountainNib.MEDIUM, val variation: Float = NORMAL_VARIATION) {
    companion object { const val NORMAL_VARIATION = 0.5f }
}

/** Points whose pressure is the line's width there, as a part of [size] (of [NibInk.FULL]). */
class NibLine(val size: Float, val points: List<StrokePoint>)

/**
 * Turns what the pen did into the line a nib leaves (Dec 2026). The width at each point is worked out
 * once, when the stroke is written, and saved in place of the pressure (Pen.FOUNTAIN_NIB), so the
 * line stays the same when it is moved, resized, partly erased, synced or shown at another zoom.
 */
object NibInk {
    /** maxPressure of a saved nib stroke: a pressure this high is the stroke's full size. */
    const val FULL = 4096

    /** No line gets thinner than this part of the nib's width, nor than [HAIRLINE] pixels. */
    private const val THINNEST = 0.30f
    private const val HAIRLINE = 0.9f

    /**
     * [points] as the pen gave them, on the page; [width]: the tool's width; [zoom]: the page's zoom
     * while writing, which makes the speed that of the hand. Works on a stroke still being written
     * too: a new point only changes the last few before it.
     */
    fun line(points: List<StrokePoint>, maxPressure: Float, width: Float, use: NibUse, zoom: Float = 1f): NibLine {
        val nib = use.nib
        val nibWidth = width * nib.scale
        val amount = (if (use.variation.isFinite()) use.variation.coerceIn(0f, 1f) else NibUse.NORMAL_VARIATION) * 2
        val size = nibWidth * widest(nib, amount)
        if (points.isEmpty()) return NibLine(size, points)
        val n = points.size
        val x = FloatArray(n) { points[it].x }
        val y = FloatArray(n) { points[it].y }
        steady(points, x, y)
        val along = distances(x, y)
        val length = along[n - 1]

        // Without real pressure (a finger, a plain stylus) direction and speed say more
        val first = points[0].pressure
        val pressed = first != null && n > 1 && points.any { it.pressure != first }
        val stand = if (pressed || n == 1) 1f else 1.6f
        val thin = (1 - (1 - nib.thin) * amount).coerceIn(0.14f, 1f)
        val edge = nib.angle * PI.toFloat() / 180
        val speeds = speeds(points, along)
        val corner = corners(x, y, along, 1.5f / zoom)

        val reach = max(2f / zoom, nibWidth * 0.45f)
        val widths = FloatArray(n)
        var direction = Float.NaN
        var pressure = 0f
        var speed = 0f
        var was = 0f
        for (i in 0 until n) {
            val step = if (i == 0) 0f else along[i] - along[i - 1]
            // The direction over a short way before and after the point, not between two jittery samples
            // and never round a corner, where a stroke down meets one up
            var a = i
            while (a > 0 && along[i] - along[a] < reach && (a == i || !corner[a])) a--
            var b = i
            while (b < n - 1 && along[b] - along[i] < reach && !corner[b]) b++
            val dx = x[b] - x[a]
            val dy = y[b] - y[a]
            if (hypot(dx, dy) > 0.3f / zoom) direction = atan2(dy, dx)

            val p = if (pressed) ((points[i].pressure ?: 0f) / maxPressure).coerceIn(0f, 1f) else 0f
            val ease = if (i == 0) 1f else 1 - exp(-step / max(1.5f / zoom, nibWidth * 0.8f))
            pressure += (p - pressure) * ease
            speed += (hurry(speeds[i] * zoom) - speed) * ease

            var w = nibWidth
            w *= if (direction.isNaN()) (1 + thin) / 2 else across(direction, edge, thin)
            // y grows down the page: sin is 1 straight down, -1 straight up
            if (!direction.isNaN()) w *= 1 + nib.down * amount * stand * sin(direction)
            if (pressed) w *= 1 + nib.press * amount * (pressure.pow(0.7f) - 0.53f) * 2
            w *= 1 + nib.speed * amount * stand * (0.3f - speed) * 1.4f
            w = max(w, max(nibWidth * THINNEST * if (nib == FountainNib.STUB) 0.7f else 1f, HAIRLINE / zoom))
            // Thick runs into thin over a short way
            was = if (i == 0) w else was + (w - was) * (1 - exp(-step / max(1f / zoom, nibWidth * 0.3f)))
            widths[i] = was
        }
        // A dot of an i or a full stop: one round touch of the nib
        if (length < nibWidth) {
            val dot = max(widths.max(), nibWidth * (1 + thin) / 2)
            widths.fill(dot)
        }
        return NibLine(size, points.mapIndexed { i, point ->
            point.copy(x = x[i], y = y[i], pressure = (widths[i] / size).coerceIn(0f, 1f) * FULL)
        })
    }

    /** Where the line turns by more than 60 degrees within [near] on either side. */
    private fun corners(x: FloatArray, y: FloatArray, along: FloatArray, near: Float) = BooleanArray(x.size) { i ->
        var a = i
        while (a > 0 && along[i] - along[a] < near) a--
        var b = i
        while (b < x.size - 1 && along[b] - along[i] < near) b++
        val ax = x[i] - x[a]; val ay = y[i] - y[a]; val bx = x[b] - x[i]; val by = y[b] - y[i]
        along[i] - along[a] >= near && along[b] - along[i] >= near &&
            ax * bx + ay * by < 0.5f * hypot(ax, ay) * hypot(bx, by)
    }

    /** The width of a line drawn towards [direction] by a nib whose edge lies at [edge], against its full width. */
    private fun across(direction: Float, edge: Float, thin: Float): Float {
        val s = sin(direction + edge) // the edge rises to the right, and y grows down
        val c = cos(direction + edge)
        return sqrt(s * s + thin * thin * c * c)
    }

    private fun widest(nib: FountainNib, amount: Float) =
        (1 + nib.down * amount * 1.6f) * (1 + nib.press * amount * 0.94f) * (1 + nib.speed * amount * 1.6f * 0.42f)

    /** 0 for a slow hand, 1 for a fast one; [speed] in screen pixels per millisecond. */
    internal fun hurry(speed: Float): Float {
        val t = ((speed - 0.2f) / 1.8f).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    internal fun distances(x: FloatArray, y: FloatArray): FloatArray {
        val along = FloatArray(x.size)
        for (i in 1 until x.size) along[i] = along[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        return along
    }

    /** Page pixels per millisecond at each point, over the last 25 ms or so; 0.75 where the times are missing. */
    internal fun speeds(points: List<StrokePoint>, along: FloatArray): FloatArray {
        var from = 0
        val out = FloatArray(points.size)
        for (i in points.indices) {
            val now = points[i].dt?.toInt()
            while (from < i - 1 && now != null && now - (points[from + 1].dt?.toInt() ?: 0) >= 25) from++
            val time = if (now == null) 0 else now - (points[from].dt?.toInt() ?: 0)
            out[i] = if (time > 0) (along[i] - along[from]) / time else if (i > 0) out[i - 1] else Float.NaN
        }
        // The first points have no way behind them yet: they go at the pace that follows
        val known = out.firstOrNull { !it.isNaN() } ?: NEUTRAL_SPEED
        for (i in out.indices) if (out[i].isNaN()) out[i] = known else break
        return out
    }

    private const val NEUTRAL_SPEED = 0.75f

    /** Evens out the digitiser's jitter between close samples; corners and the two ends stay where they are. */
    private fun steady(points: List<StrokePoint>, x: FloatArray, y: FloatArray) {
        for (i in 1 until points.size - 1) {
            val a = points[i - 1]; val b = points[i]; val c = points[i + 1]
            val ax = b.x - a.x; val ay = b.y - a.y; val bx = c.x - b.x; val by = c.y - b.y
            val la = hypot(ax, ay); val lb = hypot(bx, by)
            if (la > 12 || lb > 12 || ax * bx + ay * by < 0.6f * la * lb) continue
            x[i] = (a.x + 2 * b.x + c.x) / 4
            y[i] = (a.y + 2 * b.y + c.y) / 4
        }
    }
}

/** The nib [pen] writes with; null for every pen but the Fountain. */
fun PenSetting.nibFor(pen: Pen): NibUse? = if (pen == Pen.FOUNTAIN) NibUse(FountainNib.of(nib), variation) else null

/**
 * A stroke as the Fountain pen's [use] writes it, from one with the pen's own samples; any other
 * pen's stroke, or one without a nib, stays as it is.
 */
fun Stroke.writtenWith(use: NibUse?, zoom: Float = 1f): Stroke {
    if (use == null || pen != Pen.FOUNTAIN || points.isEmpty()) return this
    val line = NibInk.line(points, maxPressure.coerceAtLeast(1).toFloat(), size, use, zoom)
    return copy(
        pen = Pen.FOUNTAIN_NIB, size = line.size, points = line.points, maxPressure = NibInk.FULL,
        left = points.minOf { it.x } - line.size, right = points.maxOf { it.x } + line.size,
        top = points.minOf { it.y } - line.size, bottom = points.maxOf { it.y } + line.size,
    )
}
