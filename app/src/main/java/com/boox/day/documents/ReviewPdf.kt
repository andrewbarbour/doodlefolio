package com.boox.day.documents

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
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
import com.boox.day.editor.drawing.markerAlpha
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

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

        /** A PDF ink line has one width: for the pens that follow pressure, their width at the line's average pressure. */
        internal fun inkWidth(stroke: Stroke): Float = when (stroke.pen) {
            Pen.FOUNTAIN, Pen.BRUSH, Pen.PENCIL -> {
                val pressed = stroke.points.map { it.pressure ?: 0f }.average().toFloat() / stroke.maxPressure.coerceAtLeast(1)
                stroke.size * (0.6f + 0.4f * pressed.coerceIn(0f, 1f))
            }
            else -> stroke.size
        }

        internal fun rgb(color: Int) = floatArrayOf(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
    }
}
