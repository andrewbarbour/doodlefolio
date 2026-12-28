package com.boox.day.editor.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class CardKeyboardTest {
    @Test
    fun typesAtTheCursor() {
        val v = typeInto(TextFieldValue("Call Ana", TextRange(4)), " back")
        assertEquals("Call back Ana", v.text)
        assertEquals(TextRange(9), v.selection)
    }

    @Test
    fun typingReplacesTheSelection() {
        val v = typeInto(TextFieldValue("Call Ana", TextRange(8, 5)), "Bo")
        assertEquals("Call Bo", v.text)
        assertEquals(TextRange(7), v.selection)
    }

    @Test
    fun backspaceDeletesBeforeTheCursorOrTheSelection() {
        assertEquals("Cal Ana", deleteBack(TextFieldValue("Call Ana", TextRange(4))).text)
        assertEquals("Call ", deleteBack(TextFieldValue("Call Ana", TextRange(5, 8))).text)
        val start = TextFieldValue("Call", TextRange(0))
        assertEquals(start, deleteBack(start))
    }

    @Test
    fun backspaceTakesAWholeEmoji() {
        val v = deleteBack(TextFieldValue("ok 😀", TextRange(5)))
        assertEquals("ok ", v.text)
        assertEquals(TextRange(3), v.selection)
    }

    @Test
    fun oneLineFieldsGetNoNewLinesAndStayWithinTheLimit() {
        val v = fitTyped(TextFieldValue("ab\ncdef", TextRange(7)), max = 5, singleLine = true)
        assertEquals("ab cd", v.text)
        assertEquals(TextRange(5), v.selection)
        assertEquals("a\nb", fitTyped(TextFieldValue("a\nb"), max = 10, singleLine = false).text)
    }

    @Test
    fun rowsFitTenKeyWidthsAndNoKeyIsRepeated() {
        assertEquals(listOf(10, 9, 7), LETTER_ROWS.map { it.length })
        assertEquals(listOf(10, 9), SYMBOL_ROWS.take(2).map { it.length })
        assertEquals(('a'..'z').toList(), LETTER_ROWS.joinToString("").toList().sorted())
        val symbols = SYMBOL_ROWS.joinToString("")
        assertEquals(symbols.length, symbols.toSet().size)
    }

    @Test
    fun aSentenceStartsWithACapital() {
        fun at(text: String) = startsSentence(TextFieldValue(text, TextRange(text.length)))
        assertEquals(listOf(true, true, true, true, true), listOf("", "  ", "Done. ", "Why?  ", "One\n").map(::at))
        assertEquals(listOf(false, false, false, false), listOf("Call", "Call ", "v1.", "a, ").map(::at))
        assertEquals(true, startsSentence(TextFieldValue("Call", TextRange(0))))
    }
}
