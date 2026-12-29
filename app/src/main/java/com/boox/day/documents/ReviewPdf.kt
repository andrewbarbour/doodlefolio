package com.boox.day.documents

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Page
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.StructuredText
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.boox.day.data.db.Stroke
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.isWideMarker
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.drawing.markerAlpha
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

class UnreadablePdf(message: String) : Exception(message)

/**
 * One open PDF (mupdf). A mupdf document belongs to one thread at a time, so everything here runs on
 * [thread], one call after another.
 */
class ReviewPdf private constructor(private val document: Document, val pageCount: Int) {
    private var index = -1
    private var page: Page? = null
    private var text: StructuredText? = null
    private var closed = false

    /** Loads page [i] if it isn't the one loaded, and returns it. */
    private fun page(i: Int): Page {
        page?.let { if (index == i) return it }
        text?.destroy(); text = null
        page?.destroy(); page = null
        return document.loadPage(i).also { page = it; index = i }
    }

    /** The page's height in page units. */
    suspend fun height(i: Int): Float = withContext(thread) {
        val b = page(i).bounds
        ReviewStore.PAGE_WIDTH * (b.y1 - b.y0) / (b.x1 - b.x0)
    }

    /** The part [clip] (pixels) of page [i] drawn [width] pixels wide. Null once closed. */
    suspend fun render(i: Int, width: Float, clip: Rect): Bitmap? = withContext(thread) {
        if (closed || clip.isEmpty) return@withContext null
        val p = page(i)
        val b = p.bounds
        val scale = width / (b.x1 - b.x0)
        val bitmap = Bitmap.createBitmap(clip.width(), clip.height(), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val device = AndroidDrawDevice(bitmap)
        try {
            p.run(device, Matrix(scale, 0f, 0f, scale, -b.x0 * scale - clip.left, -b.y0 * scale - clip.top), null)
        } finally {
            device.close()
            device.destroy()
        }
        bitmap
    }

    class Selected(val text: String, val quads: List<List<Float>>)

    /** The printed text from [ax],[ay] to [bx],[by] (page units); null where there is none, as on a scan. */
    suspend fun select(i: Int, ax: Float, ay: Float, bx: Float, by: Float): Selected? = withContext(thread) {
        if (closed) return@withContext null
        val p = page(i)
        val b = p.bounds
        val k = (b.x1 - b.x0) / ReviewStore.PAGE_WIDTH
        val words = text ?: p.toStructuredText().also { text = it }
        val from = Point(ax * k + b.x0, ay * k + b.y0)
        val to = Point(bx * k + b.x0, by * k + b.y0)
        words.snapSelection(from, to, StructuredText.SELECT_WORDS)
        val quads = words.highlight(from, to).orEmpty().map { q ->
            listOf(q.ul_x, q.ul_y, q.ur_x, q.ur_y, q.lr_x, q.lr_y, q.ll_x, q.ll_y)
                .mapIndexed { n, v -> (v - if (n % 2 == 0) b.x0 else b.y0) / k }
        }
        if (quads.isEmpty()) null else Selected(words.copy(from, to).orEmpty().replace(Regex("\\s+"), " ").trim(), quads)
    }

    /** The printed text inside [quads] (lines, or parts of them), each drawn in to its first and last letter; null where there is none. */
    suspend fun within(i: Int, quads: List<List<Float>>): Selected? = withContext(thread) {
        if (closed) return@withContext null
        val p = page(i)
        val b = p.bounds
        val k = (b.x1 - b.x0) / ReviewStore.PAGE_WIDTH
        val words = text ?: p.toStructuredText().also { text = it }
        val letters = words.blocks.orEmpty().flatMap { block -> block.lines.orEmpty().flatMap { it.chars.orEmpty().toList() } }
        val lines = quads.mapNotNull { q ->
            val dx = q[2] - q[0]; val dy = q[3] - q[1]
            val ex = q[6] - q[0]; val ey = q[7] - q[1]
            val across = dx * dx + dy * dy
            val down = ex * ex + ey * ey
            // Where a point is in the line, from 0 to 1 each way
            fun along(x: Float, y: Float) = (((x - b.x0) / k - q[0]) * dx + ((y - b.y0) / k - q[1]) * dy) / across
            fun below(x: Float, y: Float) = (((x - b.x0) / k - q[0]) * ex + ((y - b.y0) / k - q[1]) * ey) / down
            val inside = letters.filter { c ->
                val x = (c.quad.ul_x + c.quad.lr_x) / 2; val y = (c.quad.ul_y + c.quad.lr_y) / 2
                along(x, y) in 0f..1f && below(x, y) in 0f..1f
            }.dropWhile { Character.isWhitespace(it.c) }.dropLastWhile { Character.isWhitespace(it.c) }
            if (inside.isEmpty()) return@mapNotNull null
            val from = inside.minOf { minOf(along(it.quad.ul_x, it.quad.ul_y), along(it.quad.ur_x, it.quad.ur_y)) }.coerceIn(0f, 1f)
            val to = inside.maxOf { maxOf(along(it.quad.ul_x, it.quad.ul_y), along(it.quad.ur_x, it.quad.ur_y)) }.coerceIn(0f, 1f)
            inside.joinToString("") { String(Character.toChars(it.c)) } to TextHighlights.part(q, from, to)
        }
        if (lines.isEmpty()) null else Selected(lines.joinToString(" ") { it.first }.replace(Regex("\\s+"), " ").trim(), lines.map { it.second })
    }

    suspend fun close() = withContext(thread) {
        if (!closed) {
            closed = true
            text?.destroy(); page?.destroy(); document.destroy()
        }
    }

    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        private val thread = Dispatchers.IO.limitedParallelism(1)

        suspend fun open(file: File): ReviewPdf = withContext(thread) {
            val document = openDocument(file)
            ReviewPdf(document, document.countPages())
        }

        suspend fun requireReadable(file: File) = withContext(thread) { openDocument(file).destroy() }

        private fun openDocument(file: File): Document {
            val document = try {
                Document.openDocument(file.absolutePath)
            } catch (e: RuntimeException) {
                throw UnreadablePdf("This file couldn't be opened as a PDF.")
            }
            val problem = when {
                document.needsPassword() -> "This PDF needs a password, so it can't be opened here."
                document !is PDFDocument -> "This file isn't a PDF."
                document.countPages() == 0 -> "This PDF has no pages."
                else -> return document
            }
            document.destroy()
            throw UnreadablePdf(problem)
        }

        /**
         * Writes a copy of [source] with [marks] (by page) to [target], as ordinary PDF annotations:
         * any reader shows them, and one with editing tools can change them. [source] isn't touched.
         */
        suspend fun export(source: File, target: File, marks: Map<Int, Marks>) = withContext(thread) {
            source.copyTo(target, overwrite = true)
            val document = openDocument(target) as PDFDocument
            val rewritten = File(target.path + ".new")
            try {
                for ((i, onPage) in marks) {
                    if (i !in 0 until document.countPages()) continue
                    val page = document.loadPage(i) as PDFPage
                    try {
                        annotate(page, onPage)
                    } finally {
                        page.destroy()
                    }
                }
                if (document.canBeSavedIncrementally()) document.save(target.absolutePath, "incremental")
                else document.save(rewritten.absolutePath, "")
            } finally {
                document.destroy()
            }
            if (rewritten.exists()) {
                rewritten.copyTo(target, overwrite = true)
                rewritten.delete()
            }
        }

        private fun annotate(page: PDFPage, marks: Marks) {
            val b = page.bounds
            val k = (b.x1 - b.x0) / ReviewStore.PAGE_WIDTH
            fun at(x: Float, y: Float) = Point(x * k + b.x0, y * k + b.y0)
            for (note in marks.notes.filter { it.sourceType == ReviewStore.TEXT_HIGHLIGHT }) {
                val quads = ReviewStore.quadsOf(note).map { q ->
                    val ul = at(q[0], q[1]); val ur = at(q[2], q[3]); val lr = at(q[4], q[5]); val ll = at(q[6], q[7])
                    Quad(ul.x, ul.y, ur.x, ur.y, ll.x, ll.y, lr.x, lr.y)
                }
                if (quads.isEmpty()) continue
                finish(page.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT)) {
                    setQuadPoints(quads.toTypedArray())
                    setColor(rgb(note.backgroundColor))
                    setOpacity(markerAlpha(note.backgroundColor) / 255f)
                }
            }
            // Marker and highlighter bands go under the pen
            for (stroke in marks.strokes.sortedBy { !it.pen.isWideMarker }) {
                finish(page.createAnnotation(PDFAnnotation.TYPE_INK)) {
                    setInkList(arrayOf(inkPoints(stroke).map { at(it.first, it.second) }.toTypedArray()))
                    setBorderWidth(inkWidth(stroke) * k)
                    setColor(rgb(stroke.color))
                    val opacity = if (stroke.pen.isWideMarker) markerAlpha(stroke.color) / 255f else Color.alpha(stroke.color) / 255f
                    if (opacity < 1f) setOpacity(opacity)
                }
            }
            for (note in marks.notes.filter { it.sourceType == ReviewStore.COMMENT }) {
                val p = at(note.x, note.y)
                finish(page.createAnnotation(PDFAnnotation.TYPE_TEXT)) {
                    setRect(com.artifex.mupdf.fitz.Rect(p.x - 10f, p.y - 10f, p.x + 10f, p.y + 10f))
                    setIcon("Comment")
                    setColor(floatArrayOf(1f, 0.92f, 0.23f))
                    setContents(note.content)
                }
            }
            page.update()
        }

        private inline fun finish(annotation: PDFAnnotation, set: PDFAnnotation.() -> Unit) {
            annotation.set()
            annotation.update()
        }

        /** A dot is a line too short to see: a PDF ink line needs two points. */
        internal fun inkPoints(stroke: Stroke): List<Pair<Float, Float>> {
            val points = stroke.points.map { it.x to it.y }
            return if (points.size == 1) listOf(points[0], points[0].first + 0.5f to points[0].second) else points
        }

        /** A PDF ink line has one width: for the pens that follow pressure, the line's average width. */
        internal fun inkWidth(stroke: Stroke): Float = when (stroke.pen) {
            Pen.BRUSH -> drawnWidth(stroke) ?: pressedWidth(stroke)
            Pen.FOUNTAIN, Pen.PENCIL -> pressedWidth(stroke)
            Pen.FOUNTAIN_NIB -> stroke.size *
                (stroke.points.map { it.pressure ?: 0f }.average() / stroke.maxPressure.coerceAtLeast(1)).toFloat()
            else -> stroke.size
        }

        private fun pressedWidth(stroke: Stroke): Float {
            val pressed = stroke.points.map { it.pressure ?: 0f }.average().toFloat() / stroke.maxPressure.coerceAtLeast(1)
            return stroke.size * (0.6f + 0.4f * pressed.coerceIn(0f, 1f))
        }

        /**
         * The average width [stroke] has on screen. Only the pen library knows how wide its Brush gets,
         * so this draws the line pulled out straight (it can't cross itself then) and divides the ink
         * by the length. Null when nothing was drawn.
         */
        internal fun drawnWidth(stroke: Stroke): Float? {
            if (stroke.points.size < 2) return null
            val margin = stroke.size * 4 + 8
            var total = 0.0
            var length = 0.0
            var from = 0
            while (from < stroke.points.lastIndex) {
                // One piece of the line, short enough for a small picture
                val piece = mutableListOf(stroke.points[from].copy(x = margin, y = margin))
                var x = 0f
                var i = from
                while (i < stroke.points.lastIndex && (i == from || x < STRAIGHT_PIECE)) {
                    val a = stroke.points[i]
                    val p = stroke.points[++i]
                    // A page is about 2000 units, so no step comes near this limit
                    x += hypot(p.x - a.x, p.y - a.y).coerceAtMost(STRAIGHT_PIECE)
                    piece += p.copy(x = margin + x, y = margin)
                }
                from = i
                val ink = inkArea(stroke.copy(points = piece), ceil(x + 2 * margin).toInt(), ceil(2 * margin).toInt())
                // ink = width x length + the two round ends (a circle), solved for the width
                val width = (sqrt(x.toDouble() * x + PI * ink) - x) * 2 / PI
                val weight = x + 0.01
                total += width * weight
                length += weight
            }
            return (total / length).toFloat().takeIf { it > 0.1f }
        }

        /** How many pixels of a [w] x [h] picture [stroke] covers. */
        private fun inkArea(stroke: Stroke, w: Int, h: Int): Double {
            val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                drawStroke(Canvas(picture), stroke, Offset.Zero, colorOverride = Color.BLACK)
                val pixels = IntArray(w * h)
                picture.getPixels(pixels, 0, w, 0, 0, w, h)
                return pixels.sumOf { (it ushr 24).toLong() } / 255.0
            } finally {
                picture.recycle()
            }
        }

        private const val STRAIGHT_PIECE = 2000f

        internal fun rgb(color: Int) = floatArrayOf(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
    }
}
