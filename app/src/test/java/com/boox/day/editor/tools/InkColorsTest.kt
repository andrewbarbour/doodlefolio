package com.boox.day.editor.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The colour helpers and Everyday's five writing colours (Dec 2026, colour picker redesign stages 3 and 8). */
class InkColorsTest {

    @Test
    fun theFiveStartingColoursInOrder() {
        assertEquals(
            listOf("Black" to 0xFF202124, "Blue" to 0xFF2459C4, "Red" to 0xFFC43D43, "Green" to 0xFF27865B, "Purple" to 0xFF9454B5)
                .map { (name, argb) -> NamedColor(name, argb.toInt()) },
            listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)
        )
    }

    @Test
    fun aToolsColourMatchesAPaletteColourWhateverItsOpacity() {
        assertEquals(InkColors.BLUE, InkColors.matching(0xFF2459C4.toInt(), listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)))
        assertEquals(InkColors.BLUE, InkColors.matching(0x802459C4.toInt(), listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)))
        assertNull(InkColors.matching(android.graphics.Color.BLACK, listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)))  // the old black is not Everyday's black
        assertNull(InkColors.matching(0xFFFFEB3B.toInt(), listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)))
    }

    @Test
    fun lightColoursGetAnOutlineAndTheWritingColoursDoNot() {
        for (light in listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFFCCCCCC, 0xFFEEEEEE)) assertTrue(light.toString(16), InkColors.isLight(light.toInt()))
        for (color in listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)) assertFalse(color.name, InkColors.isLight(color.argb))
        assertFalse(InkColors.isLight(android.graphics.Color.BLACK))
    }
}
