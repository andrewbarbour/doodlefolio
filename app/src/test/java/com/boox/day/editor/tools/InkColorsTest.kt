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

    @Test
    fun theToolIconStandsOutOnItsColour() {
        // Light colours (the Highlighter's yellows, pastels, white, light grey) get a dark icon
        for (light in listOf(0xFFFFEB3B, 0xFFFFF59D, 0xFFF6E3A1, 0xFFC5E1A5, 0xFFFFFFFF, 0xFFCCCCCC, 0xFFFFB74D, 0xFF80DEEA))
            assertEquals(light.toString(16), InkColors.ICON_DARK, InkColors.iconOn(light.toInt()))
        // Dark and strong colours keep the white icon
        for (dark in listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE))
            assertEquals(dark.name, InkColors.ICON_LIGHT, InkColors.iconOn(dark.argb))
        // Whichever it picks reads at least 4.5 : 1 on every built-in colour, or the best of the two
        for (palette in BuiltInPalettes.all) for (c in palette.colors) {
            val icon = InkColors.iconOn(c.argb)
            val other = if (icon == InkColors.ICON_DARK) InkColors.ICON_LIGHT else InkColors.ICON_DARK
            assertTrue(c.name, InkColors.contrast(icon, c.argb) >= InkColors.contrast(other, c.argb))
            assertTrue(c.name, InkColors.contrast(icon, c.argb) >= 3.0)
        }
    }
}
