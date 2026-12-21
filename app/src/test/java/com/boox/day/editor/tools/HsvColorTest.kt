package com.boox.day.editor.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The custom colour editor's colour maths and hex codes (Dec 2026, colour picker redesign stage 7). */
class HsvColorTest {

    @Test
    fun everyPaletteColourSurvivesTheRoundTrip() {
        // Area and slider show a colour as HSV; Apply must give back exactly the colour shown
        val colours = BuiltInPalettes.all.flatMap { it.colors } + listOf(InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN, InkColors.PURPLE)
        for (c in colours) assertEquals(c.name, c.argb, HsvColor.of(c.argb).toArgb())
    }

    @Test
    fun aSampleOfAllColoursSurvivesTheRoundTrip() {
        for (rgb in 0 until 0x1000000 step 4099) {
            val argb = (0xFF shl 24) or rgb
            assertEquals(HexColor.format(argb), argb, HsvColor.of(argb).toArgb())
        }
    }

    @Test
    fun theCornersAndHuesAreWhereExpected() {
        assertEquals(0xFFFF0000.toInt(), HsvColor(0f, 1f, 1f).toArgb())
        assertEquals(0xFF00FF00.toInt(), HsvColor(120f, 1f, 1f).toArgb())
        assertEquals(0xFF0000FF.toInt(), HsvColor(240f, 1f, 1f).toArgb())
        assertEquals(0xFFFF0000.toInt(), HsvColor(360f, 1f, 1f).toArgb())
        assertEquals(0xFFFFFFFF.toInt(), HsvColor(200f, 0f, 1f).toArgb())
        assertEquals(0xFF000000.toInt(), HsvColor(200f, 0.7f, 0f).toArgb())
    }

    @Test
    fun aGreyKeepsTheHueItHad() {
        assertEquals(HsvColor(210f, 0f, 0.5019608f), HsvColor.of(0xFF808080.toInt(), keepHue = 210f))
        assertEquals(HsvColor(210f, 0.4f, 0f), HsvColor.of(0xFF000000.toInt(), keepHue = 210f, keepSaturation = 0.4f))
    }

    @Test
    fun theEditorsColoursAreOpaqueWhateverTheToolsAlpha() {
        // A colour that came with an alpha (a tool's opacity) still gives an opaque colour
        assertEquals(0xFF2459C4.toInt(), HsvColor.of(0x662459C4).toArgb())
    }

    @Test
    fun validHexCodesAreRead() {
        assertEquals(0xFF2459C4.toInt(), HexColor.parse("#2459C4"))
        assertEquals(0xFF2459C4.toInt(), HexColor.parse("2459c4"))
        assertEquals(0xFF2459C4.toInt(), HexColor.parse("  #2459C4 "))
        assertEquals(0xFF2255CC.toInt(), HexColor.parse("#25C"))
        assertEquals("#2459C4", HexColor.format(0x802459C4.toInt()))
    }

    @Test
    fun invalidHexCodesCannotBeApplied() {
        for (bad in listOf("", "#", "#12", "#1234", "#12345", "#1234567", "#GG0000", "#12 345", "red", "##123456", "#80FF0000")) {
            assertNull(bad, HexColor.parse(bad))
        }
    }

    @Test
    fun theFieldKeepsOnlyWhatCanMakeACode() {
        assertEquals("#2459C4", HexColor.clean("#2459c4"))
        assertEquals("#ABC", HexColor.clean("#a-b c"))
        assertEquals("#123456", HexColor.clean("#12345678"))
        assertEquals("123456", HexColor.clean("123456"))
        assertEquals("#12", HexColor.clean("#1#2"))
        assertEquals("", HexColor.clean("xyz"))
    }
}
