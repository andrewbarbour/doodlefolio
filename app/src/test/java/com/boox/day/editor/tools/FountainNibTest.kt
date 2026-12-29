package com.boox.day.editor.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.data.db.decodeStrokePoints
import com.boox.day.data.db.encodeStrokePoints
import com.boox.day.data.model.SimplePointF
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import com.boox.day.editor.utils.PreciseEraser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The Fountain pen's nibs (Dec 2026). Pictures go to build/nib-previews. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FountainNibTest {
    /** A straight line of [length] at [degrees] (0 right, 90 down the page), a sample every 5 ms. */
    private fun line(degrees: Int, length: Float = 100f, pressure: Float? = 1600f, pace: Float = 0.6f, x: Float = 200f, y: Float = 200f): List<StrokePoint> {
        val a = degrees * PI.toFloat() / 180
        val n = (length / (pace * 5)).toInt()
        return (0..n).map { i ->
            StrokePoint(x + cos(a) * length * i / n, y + sin(a) * length * i / n, pressure?.let { it + i % 2 }, dt = (i * 5).toUShort())
        }
    }

    private fun raw(points: List<StrokePoint>, width: Float = 6f, color: Int = Color.BLACK) = Stroke(
        size = width, pen = Pen.FOUNTAIN, color = color, maxPressure = 4096, points = points, pageId = "p",
        left = points.minOf { it.x }, right = points.maxOf { it.x }, top = points.minOf { it.y }, bottom = points.maxOf { it.y },
    )

    private fun widths(s: Stroke) = s.points.map { s.size * it.pressure!! / s.maxPressure }
    private fun widthOf(points: List<StrokePoint>, nib: FountainNib = FountainNib.MEDIUM, variation: Float = 0.5f) =
        widths(raw(points).writtenWith(NibUse(nib, variation))).let { it[it.size / 2] }

    @Test
    fun downIsThickerThanUpForEveryNib() {
        for (nib in FountainNib.entries) for (pressure in listOf(1600f, null)) {
            val down = widthOf(line(100, pressure = pressure), nib)
            val up = widthOf(line(-55, pressure = pressure), nib)
            val back = widthOf(line(-80, pressure = pressure), nib)
            assertTrue("$nib: down $down, up $up", down > up * 1.04f)
            assertTrue("$nib: down $down, straight up $back", down > back)
        }
    }

    @Test
    fun theNibsDifferInCharacterAndNotOnlyInSize() {
        val contrast = FountainNib.entries.map { widthOf(line(100), it) / widthOf(line(-35), it) }
        assertEquals("each varies more than the one before", contrast.sorted(), contrast)
        assertTrue("$contrast", contrast.first() < 1.25f && contrast[2] in 1.3f..2.1f && contrast.last() > 2.5f)
        val stub = FountainNib.STUB
        assertTrue("a stub's cross stroke is thin", widthOf(line(100), stub) > 2 * widthOf(line(0), stub))
        val down = FountainNib.entries.map { widthOf(line(100), it) }
        assertEquals(down.sorted(), down)
    }

    @Test
    fun pressureAndPaceCountALittle() {
        val normal = widthOf(line(100))
        val hard = widthOf(line(100, pressure = 3600f))
        val light = widthOf(line(100, pressure = 200f))
        assertTrue("$light $normal $hard", light < normal && normal < hard && hard < light * 1.9f)
        assertTrue(widthOf(line(100, pace = 2f)) < widthOf(line(100, pace = 0.15f)))
        // Even the faintest, fastest stroke along the edge is seen
        assertTrue(widthOf(line(-20, pressure = 1f, pace = 4f), FountainNib.STUB, 1f) >= 0.9f)
        // Without variation a line keeps its width whatever the way it goes
        assertEquals(widthOf(line(100), variation = 0f), widthOf(line(-35), variation = 0f), 0.01f)
    }

    @Test
    fun thickRunsIntoThinWithoutSteps() {
        for (nib in FountainNib.entries) {
            val s = writing(nib)
            val w = widths(s)
            for (i in 1 until w.size) assertTrue("$nib: ${w[i - 1]} to ${w[i]}", abs(w[i] - w[i - 1]) < s.size * 0.16f)
        }
    }

    @Test
    fun theLineBeingWrittenStaysPutWhenThePenLifts() {
        val points = loops(4)
        val whole = raw(points).writtenWith(NibUse())
        for (n in listOf(60, 120, 200)) {
            val soFar = raw(points.take(n)).writtenWith(NibUse())
            for (i in 0 until n - 6) {
                assertEquals(widths(whole)[i], widths(soFar)[i], 0.02f)
                assertEquals(whole.points[i].x, soFar.points[i].x, 0.001f)
            }
        }
    }

    @Test
    fun otherPensAndOldFountainStrokesAreLeftAlone() {
        val old = raw(line(90))
        assertSame(old, old.writtenWith(null))
        val ball = old.copy(pen = Pen.BALLPEN)
        assertSame(ball, ball.writtenWith(NibUse()))
        assertNull(PenSetting(5f, Color.BLACK).nibFor(Pen.BALLPEN))
        assertEquals(NibUse(FountainNib.MEDIUM, 0.5f), PenSetting(5f, Color.BLACK).nibFor(Pen.FOUNTAIN))
        assertEquals(FountainNib.MEDIUM, FountainNib.of("unknown"))
    }

    @Test
    fun savingAndErasingKeepTheWidths() {
        val s = writing(FountainNib.BROAD)
        val saved = decodeStrokePoints(encodeStrokePoints(s.points))
        s.points.zip(saved).forEach { (a, b) -> assertEquals(a.pressure!!, b.pressure!!, 1f) }
        val cut = PreciseEraser(listOf(SimplePointF(150f, 0f), SimplePointF(150f, 200f)), 4f).cut(s)!!
        assertTrue(cut.size > 1)
        for (piece in cut) {
            assertEquals(Pen.FOUNTAIN_NIB, piece.pen)
            for (p in piece.points) s.points.find { it.x == p.x && it.y == p.y }?.let { assertEquals(it.pressure, p.pressure) }
        }
    }

    @Test
    fun aSeeThroughLineIsNoDarkerWhereItCrossesItself() {
        val s = writing(FountainNib.BROAD, color = 0x80000000.toInt())
        val image = Bitmap.createBitmap(420, 200, Bitmap.Config.ARGB_8888)
        drawStroke(Canvas(image), s, Offset.Zero)
        var most = 0
        for (x in 0 until 420) for (y in 0 until 200) most = maxOf(most, Color.alpha(image.getPixel(x, y)))
        assertTrue("$most", most in 120..129)
    }

    @Test
    fun aLineHasNoGapsHoweverFastItIs() {
        for (nib in FountainNib.entries) for (pace in listOf(0.3f, 3f, 8f)) {
            val s = raw(line(20, 300f, pace = pace, x = 20f, y = 20f)).writtenWith(NibUse(nib))
            val image = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            drawStroke(Canvas(image), s, Offset.Zero)
            for (x in 24..295) assertTrue("$nib $pace gap at $x", (0 until 200).any { Color.alpha(image.getPixel(x, it)) > 100 })
        }
    }

    // ── Pictures ──

    private fun loops(count: Int, x0: Float = 30f, base: Float = 130f, height: Float = 70f, pitch: Float = 62f): List<StrokePoint> {
        val steps = count * 60
        return (0..steps).map { i ->
            val t = i / 60f * 2 * PI.toFloat()
            val up = (1 - cos(t)) / 2
            StrokePoint(
                x0 + pitch * i / 60f - 17f * sin(t) + up * 14f, base - up * height,
                1700f - 700f * sin(t), dt = (i * 5).toUShort()
            )
        }
    }

    private fun writing(nib: FountainNib, color: Int = Color.BLACK, variation: Float = 0.5f) =
        raw(loops(5), color = color).writtenWith(NibUse(nib, variation))

    /** Words from straight and round strokes: h, o, n, a zigzag, an s curve, a dot and quick crossing lines. */
    private fun shapes(x0: Float, y0: Float): List<List<StrokePoint>> {
        fun path(vararg xy: Pair<Float, Float>): List<StrokePoint> {
            val out = ArrayList<StrokePoint>(); var time = 0
            for (k in 0 until xy.size - 1) {
                val (ax, ay) = xy[k]; val (bx, by) = xy[k + 1]
                val n = (hypot(bx - ax, by - ay) / 3).toInt().coerceAtLeast(2)
                for (i in 0 until n) { out += StrokePoint(x0 + ax + (bx - ax) * i / n, y0 + ay + (by - ay) * i / n, if (by > ay) 2100f else 1200f, dt = time.toUShort()); time += 5 }
            }
            return out
        }
        fun round(cx: Float, cy: Float, rx: Float, ry: Float, from: Int, to: Int) = (if (to > from) from..to step 8 else from downTo to step 8).map {
            val a = it * PI.toFloat() / 180
            StrokePoint(x0 + cx + rx * cos(a), y0 + cy + ry * sin(a), 1500f + 5 * (it % 7), dt = (abs(it - from) / 8 * 5).toUShort())
        }
        return listOf(
            path(0f to 0f, 0f to 70f), round(20f, 45f, 20f, 18f, -170, 0) + path(40f to 45f, 40f to 70f),
            round(75f, 50f, 20f, 20f, -60, -420), path(110f to 30f, 125f to 70f, 140f to 35f, 155f to 70f, 172f to 30f),
            round(205f, 38f, 15f, 12f, -20, -270) + round(205f, 60f, 15f, 11f, -90, 150),
            path(235f to 66f, 236f to 67f), path(250f to 10f, 300f to 70f), path(300f to 10f, 250f to 70f), path(250f to 80f, 320f to 78f),
        )
    }

    @Test
    fun pictures() {
        val dir = File("build/nib-previews").apply { mkdirs() }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; color = Color.GRAY }
        fun sheet(name: String, zoom: Float, w: Int, h: Int, draw: (Canvas) -> Unit) {
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image); canvas.drawColor(Color.WHITE); canvas.scale(zoom, zoom); draw(canvas)
            File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        sheet("nibs", 1.6f, 1300, 1330) { canvas ->
            FountainNib.entries.forEachIndexed { row, nib ->
                val y = row * 138f
                canvas.drawText(nib.label, 6f, y + 16, label)
                val ink = if (row % 2 == 0) Color.BLACK else 0xFF1E3A8A.toInt()
                drawStroke(canvas, writing(nib, ink), Offset(0f, y - 12))
                shapes(430f, y + 45).forEach { drawStroke(canvas, raw(it, color = ink).writtenWith(NibUse(nib)), Offset.Zero) }
            }
            drawStroke(canvas, raw(loops(5)).copy(pen = Pen.BALLPEN), Offset(0f, 5 * 138f - 12))
            shapes(430f, 5 * 138f + 45).forEach { drawStroke(canvas, raw(it), Offset.Zero) }
            canvas.drawText("Ballpoint, and the Fountain pen before", 6f, 5 * 138f + 16, label)
        }
        sheet("zoomed", 6f, 1400, 700) { canvas ->
            drawStroke(canvas, writing(FountainNib.MEDIUM, 0xFF1E3A8A.toInt()), Offset(-15f, -45f))
            shapes(130f, 8f).drop(3).take(2).forEach { drawStroke(canvas, raw(it).writtenWith(NibUse(FountainNib.STUB)), Offset(-90f, 0f)) }
        }
        val page = (0 until 1000).map { writing(FountainNib.MEDIUM) }
        val canvas = Canvas(Bitmap.createBitmap(420, 200, Bitmap.Config.ARGB_8888))
        val old = page.map { it.copy(pen = Pen.FOUNTAIN) }
        repeat(2) { val from = System.nanoTime(); old.forEach { drawStroke(canvas, it, Offset.Zero) }; println("NIB the old pen: ${(System.nanoTime() - from) / 1_000_000} ms") }
        repeat(2) { val from = System.nanoTime(); page.forEach { drawStroke(canvas, it, Offset.Zero) }; println("NIB 1000 strokes of 300 points: ${(System.nanoTime() - from) / 1_000_000} ms") }
    }
}
