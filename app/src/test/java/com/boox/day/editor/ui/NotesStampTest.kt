package com.boox.day.editor.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The Notes screen's calendar button stamps today's date (Dec 2026). */
class NotesStampTest {
    private val day = LocalDate.of(2026, 12, 14)

    @Test
    fun theStampGoesAtTheCursor() {
        val out = stampNotes(TextFieldValue("ab\ncd", TextRange(3)), focused = true, day)
        assertEquals("ab\n\n2026.12.14 - cd", out.text)
        assertEquals(TextRange(17), out.selection)
    }

    @Test
    fun theStampReplacesASelection() {
        val out = stampNotes(TextFieldValue("one two", TextRange(4, 7)), focused = true, day)
        assertEquals("one \n2026.12.14 - ", out.text)
    }

    @Test
    fun withoutFocusItGoesOnANewLineAtTheEnd() {
        assertEquals("x\n2026.12.14 - ", stampNotes(TextFieldValue("x", TextRange(0)), focused = false, day).text)
        assertEquals("2026.12.14 - ", stampNotes(TextFieldValue(""), focused = false, day).text)
        assertEquals("x\n\n2026.12.14 - ", stampNotes(TextFieldValue("x\n"), focused = false, day).text)
        // At the very start: no blank first line
        assertEquals("2026.12.14 - x", stampNotes(TextFieldValue("x", TextRange(0)), focused = true, day).text)
    }

    @Test
    fun singleDigitMonthsAndDaysArePadded() {
        assertEquals("2027.01.05 - ", stampNotes(TextFieldValue(""), true, LocalDate.of(2027, 1, 5)).text)
    }
}
