package com.boox.day.editor

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import androidx.compose.ui.geometry.Offset
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.tools.NibUse
import com.boox.day.editor.tools.writtenWith
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.toStrokePoint
import com.boox.day.editor.utils.transformToLine
import com.onyx.android.sdk.data.note.TouchPoint

/**
 * Live ink for tablets without the BOOX e-ink controller (Dec 2026), such as LCD tablets with an
 * active pen. There the controller's moveTo/quadTo do nothing, so ink only appeared once the pen
 * was lifted and the stroke reached the page surface.
 *
 * This drawable sits in the canvas's ViewOverlay, which the window draws above the SurfaceView. It
 * draws the stroke being written with the same drawStroke and page transform as the saved stroke,
 * so nothing changes when the saved stroke replaces it. A finished stroke stays until its pen list
 * has been handled and the page posted, then goes one frame later: an overlap, never a gap.
 */
internal class LiveInk(private val host: View, private val pendingPenLists: () -> Int) : Drawable() {
    enum class Kind { STROKE, LINE, ERASER, SELECTION }

    private class Trace(
        val kind: Kind, val pen: Pen, val size: Float, val color: Int, val maxPressure: Int,
        val scroll: Offset, val zoom: Float, val nib: NibUse?, val began: Long,
    ) {
        /** Page coordinates, exactly as copyInput converts them for the saved stroke. */
        val points = ArrayList<StrokePoint>()

        /** Screen coordinates, for the eraser and selection trails. */
        val screen = Path()
        var stroke: Stroke? = null
    }

    private var current: Trace? = null
    private val finished = ArrayList<Trace>()
    private var waiting = false
    private var waitedFrames = 0
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val selection = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0xFF808080.toInt()
        pathEffect = DashPathEffect(floatArrayOf(20f, 10f), 0f)
    }

    fun begin(
        point: TouchPoint, kind: Kind, pen: Pen, size: Float, color: Int, maxPressure: Int,
        scroll: Offset, zoom: Float, nib: NibUse? = null,
    ) {
        setBounds(0, 0, host.width, host.height)
        current = Trace(kind, pen, size, color, maxPressure, scroll, zoom, nib, point.timestamp).also { add(it, point) }
        host.invalidate()
    }

    fun extend(point: TouchPoint) {
        val trace = current ?: return
        add(trace, point)
        host.invalidate()
    }

    /** The pen was lifted. The trace stays until the page shows the saved result. */
    fun finish() {
        val trace = current ?: return
        current = null
        finished += trace
        awaitCommit()
    }

    /** Cancelled: nothing will be saved, so the ink goes now. */
    fun cancel() {
        current = null
        host.invalidate()
    }

    fun clear() {
        current = null
        finished.clear()
        host.invalidate()
    }

    private fun add(trace: Trace, point: TouchPoint) {
        val p = point.toStrokePoint(trace.scroll, trace.zoom)
            .copy(dt = (point.timestamp - trace.began).coerceIn(0L, 65_535L).toInt().toUShort())
        val last = trace.points.lastOrNull()
        if (last != null && last.x == p.x && last.y == p.y) return
        trace.points += p
        if (trace.points.size == 1) trace.screen.moveTo(point.x, point.y)
        else trace.screen.lineTo(point.x, point.y)
        trace.stroke = null
    }

    /** Checks once a frame whether the pen lists have been handled (and the page posted). */
    private fun awaitCommit() {
        if (waiting) return
        waiting = true
        waitedFrames = 0
        host.postOnAnimation(object : Runnable {
            override fun run() {
                waitedFrames++
                if (pendingPenLists() > 0 && waitedFrames < MAX_WAIT_FRAMES) {
                    host.postOnAnimation(this)
                    return
                }
                // One more frame: the surface post just made is shown before the live ink goes.
                host.postOnAnimation {
                    waiting = false
                    finished.clear()
                    host.invalidate()
                }
            }
        })
    }

    override fun draw(canvas: Canvas) {
        for (i in finished.indices) drawTrace(canvas, finished[i])
        current?.let { drawTrace(canvas, it) }
    }

    private fun drawTrace(canvas: Canvas, trace: Trace) {
        when (trace.kind) {
            Kind.ERASER -> {
                trail.color = ERASER_TRAIL
                trail.strokeWidth = trace.size
                canvas.drawPath(trace.screen, trail)
            }
            Kind.SELECTION -> canvas.drawPath(trace.screen, selection)
            Kind.STROKE, Kind.LINE -> {
                val stroke = trace.stroke ?: strokeOf(trace)?.also { trace.stroke = it } ?: return
                canvas.save()
                canvas.scale(trace.zoom, trace.zoom)
                canvas.translate(-trace.scroll.x, -trace.scroll.y)
                drawStroke(canvas, stroke, Offset.Zero, live = true)
                canvas.restore()
            }
        }
    }

    private fun strokeOf(trace: Trace): Stroke? {
        val points = trace.points
        if (points.isEmpty()) return null
        val shown = when {
            trace.kind != Kind.LINE || points.size < 2 -> points
            // The nib's width goes by the points, so they are the saved line's
            trace.nib != null -> transformToLine(points.first(), points.last())
            else -> listOf(points.first(), points.last())
        }
        return Stroke(
            size = trace.size, pen = trace.pen, color = trace.color, maxPressure = trace.maxPressure,
            top = 0f, bottom = 0f, left = 0f, right = 0f, points = shown, pageId = "",
        ).writtenWith(trace.nib, trace.zoom)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val ERASER_TRAIL = 0x66808080
        /** About three seconds at 90 Hz: a stuck lock must not leave ink on screen for good. */
        const val MAX_WAIT_FRAMES = 270
    }
}
