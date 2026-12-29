package com.boox.day.editor.drawing

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.geometry.Offset
import com.boox.day.data.db.Stroke
import com.boox.day.editor.tools.NibInk
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws a line written with the Fountain pen's nib (Pen.FOUNTAIN_NIB, Dec 2026). The saved widths
 * (NibInk) become the two edges of one shape, so there are no steps between thick and thin and it is
 * as smooth zoomed in. The ink is solid, a touch paler where the pen went fast, with a soft rim about
 * a quarter of a pixel wide. A see-through ink is laid down as one layer: a line crossing itself doesn't darken.
 */
internal fun drawNibStroke(canvas: Canvas, stroke: Stroke, offset: Offset, color: Int) {
    if (stroke.points.isEmpty()) return
    if (stroke.points.size == 1) {
        val dot = stroke.points[0]
        val part = ((dot.pressure ?: 1f) / stroke.maxPressure.coerceAtLeast(1)).coerceIn(0f, 1f)
        canvas.drawCircle(dot.x + offset.x, dot.y + offset.y, stroke.size * part / 2, Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color })
        return
    }
    val line = NibCurve.of(stroke, offset)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val opacity = Color.alpha(color)
    val solid = color or (0xFF shl 24)
    val layered = opacity < 255
    if (layered) {
        val edge = stroke.size
        canvas.saveLayerAlpha(
            line.x.min() - edge, line.y.min() - edge, line.x.max() + edge, line.y.max() + edge, opacity
        )
    }
    val path = Path()
    // The rim: a little wider than the ink, see-through
    line.outline(path, 0, line.count - 1, RIM)
    paint.color = solid
    paint.alpha = RIM_ALPHA
    canvas.drawPath(path, paint)
    // The ink itself, in stretches of one shade
    var from = 0
    while (from < line.count) {
        var to = from
        while (to < line.count - 1 && line.shade[to + 1] == line.shade[from]) to++
        path.reset()
        line.outline(path, from, min(to + 1, line.count - 1), -RIM / 2)
        paint.color = paler(solid, line.shade[from] * SHADE_STEP)
        canvas.drawPath(path, paint)
        from = to + 1
    }
    if (layered) canvas.restore()
}

private const val RIM = 0.18f
private const val RIM_ALPHA = 110
private const val SHADES = 10
private const val SHADE_STEP = 0.009f

/** [color] with [part] of the way to white: thinner ink on white paper. */
private fun paler(color: Int, part: Float): Int {
    fun lift(c: Int) = (c + (255 - c) * part).roundToInt()
    return Color.rgb(lift(Color.red(color)), lift(Color.green(color)), lift(Color.blue(color)))
}

/** The middle of the line, as a smooth curve through the saved points, with its half width and shade. */
internal class NibCurve private constructor(
    val count: Int, val x: FloatArray, val y: FloatArray, private val half: FloatArray, val shade: IntArray
) {
    private val tx = FloatArray(count)
    private val ty = FloatArray(count)

    init {
        for (i in 0 until count) {
            val a = max(i - 1, 0); val b = min(i + 1, count - 1)
            var dx = x[b] - x[a]; var dy = y[b] - y[a]
            var l = hypot(dx, dy)
            if (l < 1e-4f && i > 0) { dx = tx[i - 1]; dy = ty[i - 1]; l = 1f }
            if (l < 1e-4f) { dx = 1f; dy = 0f; l = 1f }
            tx[i] = dx / l; ty[i] = dy / l
        }
    }

    /**
     * Adds the shape of the line from [from] to [to], [grow] wider on each side. Every part turns the
     * same way round, so overlapping parts of the path fill as one. Where the line turns more sharply
     * than it is wide its inner edge folds back; a circle there keeps the turn full.
     */
    fun outline(path: Path, from: Int, to: Int, grow: Float) {
        fun h(i: Int) = max(half[i] + grow, 0.2f)
        fun lx(i: Int) = x[i] + ty[i] * h(i)
        fun ly(i: Int) = y[i] - tx[i] * h(i)
        fun rx(i: Int) = x[i] - ty[i] * h(i)
        fun ry(i: Int) = y[i] + tx[i] * h(i)
        fun round(i: Int) = path.addCircle(x[i], y[i], h(i), Path.Direction.CW)
        round(from)
        if (to == from) return
        round(to)
        path.moveTo(lx(from), ly(from))
        for (i in from + 1..to) {
            path.quadTo(lx(i - 1), ly(i - 1), (lx(i - 1) + lx(i)) / 2, (ly(i - 1) + ly(i)) / 2)
        }
        path.lineTo(lx(to), ly(to))
        path.lineTo(rx(to), ry(to))
        for (i in to - 1 downTo from) {
            path.quadTo(rx(i + 1), ry(i + 1), (rx(i + 1) + rx(i)) / 2, (ry(i + 1) + ry(i)) / 2)
        }
        path.lineTo(rx(from), ry(from))
        path.close()
        for (i in from + 1..to) {
            val dx = x[i] - x[i - 1]; val dy = y[i] - y[i - 1]
            val left = (lx(i) - lx(i - 1)) * dx + (ly(i) - ly(i - 1)) * dy
            val right = (rx(i) - rx(i - 1)) * dx + (ry(i) - ry(i - 1)) * dy
            if (left < 0 || right < 0) { round(i - 1); round(i) }
        }
    }

    companion object {
        fun of(stroke: Stroke, offset: Offset): NibCurve {
            val points = stroke.points
            val full = stroke.maxPressure.coerceAtLeast(1).toFloat()
            // Samples in the same place say nothing about the way the line goes
            val keep = IntArray(points.size)
            var n = 0
            for (i in points.indices) {
                if (n > 0 && abs(points[i].x - points[keep[n - 1]].x) < 0.05f && abs(points[i].y - points[keep[n - 1]].y) < 0.05f) continue
                keep[n++] = i
            }
            val px = FloatArray(n) { points[keep[it]].x + offset.x }
            val py = FloatArray(n) { points[keep[it]].y + offset.y }
            val ph = FloatArray(n) { stroke.size * ((points[keep[it]].pressure ?: full) / full).coerceIn(0f, 1f) / 2 }
            val along = NibInk.distances(FloatArray(points.size) { points[it].x }, FloatArray(points.size) { points[it].y })
            val speeds = NibInk.speeds(points, along)
            val hurry = FloatArray(n) { if (points[0].dt == null) 0f else NibInk.hurry(speeds[keep[it]]) }
            for (i in 1 until n) hurry[i] = hurry[i - 1] + (hurry[i] - hurry[i - 1]) * 0.25f // no sudden shades

            val steps = IntArray(n)
            var count = 1
            for (i in 1 until n) {
                val apart = hypot(px[i] - px[i - 1], py[i] - py[i - 1])
                steps[i] = ceil(apart / STEP).toInt().coerceIn(1, 32)
                count += steps[i]
            }
            val x = FloatArray(count); val y = FloatArray(count); val half = FloatArray(count); val shade = IntArray(count)
            fun shadeOf(h: Float) = (h * (SHADES - 1)).roundToInt()
            x[0] = px[0]; y[0] = py[0]; half[0] = ph[0]; shade[0] = shadeOf(hurry[0])
            var at = 1
            for (i in 1 until n) {
                // Centripetal Catmull-Rom: goes through every point and never loops between two of them
                val a = max(i - 2, 0); val d = min(i + 1, n - 1)
                val t1 = gap(px[a], py[a], px[i - 1], py[i - 1])
                val t2 = gap(px[i - 1], py[i - 1], px[i], py[i])
                val t3 = gap(px[i], py[i], px[d], py[d])
                val m1x = slope(px[a], px[i - 1], px[i], t1, t2, t2); val m1y = slope(py[a], py[i - 1], py[i], t1, t2, t2)
                val m2x = slope(px[i - 1], px[i], px[d], t2, t3, t2); val m2y = slope(py[i - 1], py[i], py[d], t2, t3, t2)
                for (s in 1..steps[i]) {
                    val t = s / steps[i].toFloat()
                    val t22 = t * t; val t33 = t22 * t
                    val h00 = 2 * t33 - 3 * t22 + 1; val h10 = t33 - 2 * t22 + t
                    val h01 = -2 * t33 + 3 * t22; val h11 = t33 - t22
                    x[at] = h00 * px[i - 1] + h10 * m1x + h01 * px[i] + h11 * m2x
                    y[at] = h00 * py[i - 1] + h10 * m1y + h01 * py[i] + h11 * m2y
                    half[at] = ph[i - 1] + (ph[i] - ph[i - 1]) * t
                    shade[at] = shadeOf(hurry[i - 1] + (hurry[i] - hurry[i - 1]) * t)
                    at++
                }
            }
            return NibCurve(count, x, y, half, shade)
        }

        private fun gap(x0: Float, y0: Float, x1: Float, y1: Float) = sqrt(hypot(x1 - x0, y1 - y0))

        /** The curve's slope at [b] over a stretch of [stretch]; at an end of the line, that of its only neighbour. */
        private fun slope(a: Float, b: Float, c: Float, before: Float, after: Float, stretch: Float): Float = when {
            before < 1e-4f && after < 1e-4f -> 0f
            before < 1e-4f -> (c - b) * stretch / after
            after < 1e-4f -> (b - a) * stretch / before
            else -> stretch * ((b - a) / before - (c - a) / (before + after) + (c - b) / after)
        }

        private const val STEP = 2.5f
    }
}
