package com.boox.day.ocr

import com.boox.day.diagnostics.Log
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

/** One place the pen passed, and when (milliseconds). */
data class PenPoint(val x: Float, val y: Float, val at: Long)

/**
 * Reads what the pen wrote in the panel under a card (29 Dec 2026, editor/ui/PenPanel). Unlike
 * [DigitalInkService], which reads whole task lines, it keeps the capitals and punctuation as written:
 * the words go into the middle of someone's text.
 */
object PenReader {
    private const val TAG = "PenReader"

    /** The handwriting model is on the tablet. */
    val ready: Boolean get() = DigitalInkModelManager.getActiveRecognizer() != null

    /**
     * The words in [strokes], written on lines of [width], [spacing] apart. The rows are read one by one,
     * as the reader takes a single line, and follow each other with a space. [before] is the text they
     * come after: it helps to tell which words are likely. Empty when there is nothing to read.
     */
    suspend fun read(strokes: List<List<PenPoint>>, width: Float, spacing: Float, before: String): String {
        var words = ""
        for (row in rows(strokes, spacing)) {
            val more = readRow(row, width, spacing, "$before $words".trim())
            words = "$words $more".trim()
        }
        return words
    }

    /** What was written in one row; its box and the height its letters are at. */
    private class Row {
        val strokes = ArrayList<List<PenPoint>>()
        private val middles = ArrayList<Float>()
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        val middle: Float get() = middles.sorted()[middles.size / 2]

        fun add(stroke: List<PenPoint>) {
            strokes += stroke
            middles += middleOf(stroke)
            left = minOf(left, stroke.minOf { it.x })
            right = maxOf(right, stroke.maxOf { it.x })
        }
    }

    private fun middleOf(stroke: List<PenPoint>) = (stroke.minOf { it.y } + stroke.maxOf { it.y }) / 2

    /**
     * [strokes], in the order they were written, as rows from top to bottom. The ruled lines are only a
     * help, so this goes by how the pen moved and not by the lines: a new row starts where the pen goes
     * back to the left and lower, or far from every row. A dot or a crossbar added later stays in its row.
     */
    internal fun rows(strokes: List<List<PenPoint>>, spacing: Float): List<List<List<PenPoint>>> {
        val rows = ArrayList<Row>()
        var row: Row? = null
        for (stroke in strokes) {
            val now = row
            val middle = middleOf(stroke)
            val left = stroke.minOf { it.x }
            val next = when {
                now == null -> null
                middle - now.middle > spacing * 0.55f && (left < now.right - spacing || left < now.left + spacing / 2) ->
                    rows.filter { it !== now }.minByOrNull { abs(it.middle - middle) }?.takeIf { abs(it.middle - middle) < spacing * 0.4f }
                else -> {
                    val nearest = rows.minBy { abs(it.middle - middle) }
                    val away = abs(nearest.middle - middle)
                    when {
                        away > spacing * 0.9f -> null
                        away < abs(now.middle - middle) / 2 -> nearest
                        else -> now
                    }
                }
            } ?: Row().also { rows += it }
            next.add(stroke)
            row = next
        }
        return rows.sortedBy { it.middle }.map { it.strokes }
    }

    private suspend fun readRow(strokes: List<List<PenPoint>>, width: Float, spacing: Float, before: String): String {
        val recognizer = DigitalInkModelManager.getActiveRecognizer() ?: return ""
        val ink = Ink.builder()
        for (stroke in strokes) {
            val line = Ink.Stroke.builder()
            for (p in stroke) line.addPoint(Ink.Point.create(p.x, p.y, p.at))
            ink.addStroke(line.build())
        }
        val ys = strokes.flatten().map { it.y }
        val inkHeight = ys.max() - ys.min()
        // The height of one written line, which tells "o" from "O" and a comma from a "1": about twice the
        // height of the writing, and never less than the ruled lines are apart
        val lineHeight = (inkHeight * 2).coerceAtLeast(spacing)
        val context = RecognitionContext.builder()
            .setPreContext(before.takeLast(20))
            .setWritingArea(WritingArea(width, lineHeight))
            .build()
        return try {
            val words = recognizer.recognize(ink.build(), context).await().candidates.firstOrNull()?.text.orEmpty()
            words.trim().replace(Regex("\\s+"), " ")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Reading ${strokes.size} strokes failed: ${e.javaClass.simpleName}")
            ""
        }
    }
}
