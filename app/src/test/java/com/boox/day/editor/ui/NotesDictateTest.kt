package com.boox.day.editor.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class NotesDictateTest {
    @Test
    fun wordsGoAtTheCursorWithSpaces() {
        val value = TextFieldValue("call Bob tomorrow", TextRange(8))
        val out = dictateInto(value, "and Sue", atCursor = true)
        assertEquals("call Bob and Sue tomorrow", out.text)
        assertEquals(16, out.selection.start)
    }

    @Test
    fun wordsReplaceTheSelection() {
        val value = TextFieldValue("call Bob tomorrow", TextRange(5, 8))
        assertEquals("call Sue tomorrow", dictateInto(value, "Sue", atCursor = true).text)
    }

    @Test
    fun beforeTheCursorWasThereWordsGoAtTheEnd() {
        val value = TextFieldValue("buy milk", TextRange(0))
        assertEquals("buy milk and eggs", dictateInto(value, " and eggs ", atCursor = false).text)
    }

    @Test
    fun nothingSpokenChangesNothing() {
        val value = TextFieldValue("notes", TextRange(2))
        assertEquals(value, dictateInto(value, "  ", atCursor = true))
    }
}
