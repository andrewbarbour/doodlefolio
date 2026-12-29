package com.boox.day.editor.ui

import com.boox.day.ocr.PenPoint
import com.boox.day.ocr.PenReader
import org.junit.Assert.assertEquals
import org.junit.Test

/** How the writing in the panel is split into rows: lines 100 apart, small letters 40 high. */
class PenRowsTest {
    private fun stroke(x1: Float, y1: Float, x2: Float, y2: Float) = listOf(PenPoint(x1, y1, 0), PenPoint(x2, y2, 10))

    /** [letters] small letters from [x] on the line at [y], [size] high. */
    private fun word(x: Float, y: Float, letters: Int = 4, size: Float = 40f) =
        List(letters) { stroke(x + it * size, y - size, x + it * size + size * 0.7f, y) }

    private fun rowSizes(strokes: List<List<PenPoint>>) = PenReader.rows(strokes, 100f).map { it.size }

    @Test
    fun oneRow() = assertEquals(listOf(8), rowSizes(word(0f, 100f) + word(220f, 100f)))

    @Test
    fun threeRows() = assertEquals(listOf(4, 5, 2), rowSizes(word(0f, 100f) + word(0f, 200f, 5) + word(0f, 300f, 2)))

    @Test
    fun aShortWordUnderAShortWord() = assertEquals(listOf(1, 1), rowSizes(word(0f, 100f, 1) + word(0f, 200f, 1)))

    @Test
    fun aRowFurtherToTheRight() = assertEquals(listOf(2, 4), rowSizes(word(0f, 100f, 2) + word(300f, 200f)))

    @Test
    fun aRowWrittenAboveComesFirst() =
        assertEquals(listOf(3, 4), rowSizes(word(0f, 300f) + word(0f, 100f, 3)))

    @Test
    fun dotsCrossbarsTailsAndCommasStayInTheirRow() {
        val first = word(0f, 100f) + listOf(stroke(10f, 30f, 12f, 32f), stroke(0f, 45f, 30f, 45f), stroke(170f, 95f, 160f, 115f))
        assertEquals(listOf(7), rowSizes(first))
        val second = word(0f, 200f) + listOf(stroke(10f, 130f, 12f, 132f), stroke(90f, 160f, 70f, 225f))
        assertEquals(listOf(7, 6), rowSizes(first + second))
        // A dot added to the first row after the second was written
        assertEquals(listOf(8, 6), rowSizes(first + second + listOf(stroke(90f, 45f, 92f, 47f))))
    }

    @Test
    fun largeWritingAcrossTheLinesIsOneRow() {
        val large = word(0f, 285f, 5, size = 90f) + listOf(stroke(10f, 100f, 10f, 285f), stroke(100f, 150f, 104f, 155f))
        assertEquals(listOf(7), rowSizes(large))
    }
}
