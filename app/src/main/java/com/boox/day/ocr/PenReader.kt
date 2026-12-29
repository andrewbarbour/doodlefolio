package com.boox.day.ocr

import com.boox.day.diagnostics.Log
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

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
     * The words in [strokes], written on an area of [width] by [height]. [before] is the text they come
     * after: it helps to tell which words are likely. Empty when there is nothing to read.
     */
    suspend fun read(strokes: List<List<PenPoint>>, width: Float, height: Float, before: String): String {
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
        // height of the writing, as nobody fills the whole area
        val lineHeight = (inkHeight * 2).coerceIn(height / 2, height)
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
