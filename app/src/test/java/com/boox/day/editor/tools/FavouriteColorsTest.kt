package com.boox.day.editor.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared favourite colours (Dec 2026, colour picker redesign stage 3). */
class FavouriteColorsTest {

    @Test
    fun theFiveStartingColoursInOrder() {
        assertEquals(
            listOf("Black" to 0xFF202124, "Blue" to 0xFF2459C4, "Red" to 0xFFC43D43, "Green" to 0xFF27865B, "Purple" to 0xFF9454B5)
                .map { (name, argb) -> NamedColor(name, argb.toInt()) },
            FavouriteColors.defaults
        )
    }

    @Test
    fun aToolsColourMatchesItsFavouriteWhateverItsOpacity() {
        assertEquals(FavouriteColors.BLUE, FavouriteColors.matching(0xFF2459C4.toInt()))
        assertEquals(FavouriteColors.BLUE, FavouriteColors.matching(0x802459C4.toInt()))
        assertNull(FavouriteColors.matching(android.graphics.Color.BLACK))  // the old black is not the favourite black
        assertNull(FavouriteColors.matching(0xFFFFEB3B.toInt()))
    }

    @Test
    fun lightColoursGetAnOutlineAndTheFavouritesDoNot() {
        for (light in listOf(0xFFFFFFFF, 0xFFFFEB3B, 0xFFCCCCCC, 0xFFEEEEEE)) assertTrue(light.toString(16), FavouriteColors.isLight(light.toInt()))
        for (color in FavouriteColors.defaults) assertFalse(color.name, FavouriteColors.isLight(color.argb))
        assertFalse(FavouriteColors.isLight(android.graphics.Color.BLACK))
    }
}
