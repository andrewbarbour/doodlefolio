package com.boox.day.editor.utils

import com.boox.day.data.db.TextAnnotation
import com.boox.day.data.model.SimplePointF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The lasso picks up a text box when it is circled or tapped, and the top one when they overlap. */
class TextBoxAtTest {
    private fun box(id: String, x: Float, y: Float) =
        TextAnnotation(id = id, content = "words", x = x, y = y, width = 600f, height = 150f, pageId = "p")

    private val boxes = listOf(box("a", 50f, 100f), box("b", 50f, 600f), box("c", 100f, 650f))

    private fun at(vararg p: Pair<Float, Float>) = textBoxAt(p.map { SimplePointF(it.first, it.second) }, boxes)?.id

    @Test fun aTapOnTheText() = assertEquals("a", at(100f to 120f))
    @Test fun aCircleAroundIt() = assertEquals("a", at(0f to 50f, 900f to 50f, 900f to 300f, 0f to 300f))
    @Test fun theTopOneWins() = assertEquals("c", at(200f to 700f))
    @Test fun emptyPageAreaPicksNothing() {
        assertNull(at(900f to 400f))
        assertNull(textBoxAt(emptyList(), boxes))
    }
}
