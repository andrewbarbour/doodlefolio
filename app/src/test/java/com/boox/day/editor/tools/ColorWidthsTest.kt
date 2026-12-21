package com.boox.day.editor.tools

import android.app.Application
import com.boox.day.data.datastore.EditorSettingCacheManager.EditorSettings
import com.boox.day.editor.state.Mode
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A width for each colour of each tool (Dec 2026, colour picker redesign stage 9). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ColorWidthsTest {
    private val red = 0xFFC43D43.toInt()
    private val blue = 0xFF2459C4.toInt()

    @Test
    fun eachColourComesBackWithItsOwnWidth() {
        var pen = PenSetting(5f, red, 0.7f, "everyday")
        pen = pen.withWidth(3f)            // thin red
        pen = pen.withColor(blue)          // blue never used: starts at the tool's width
        assertEquals(3f, pen.strokeSize)
        pen = pen.withWidth(12f)           // thick blue
        pen = pen.withColor(red)
        assertEquals(3f, pen.strokeSize)
        pen = pen.withColor(blue)
        assertEquals(12f, pen.strokeSize)
        // Colour and width only: opacity and palette stay
        assertEquals(0.7f, pen.opacity)
        assertEquals("everyday", pen.paletteId)
    }

    @Test
    fun aWidthSetAnotherWayIsKeptForTheColour() {
        // The width changed outside the slider (the old size menu): switching away keeps it for red
        var pen = PenSetting(5f, red).copy(strokeSize = 25f)
        pen = pen.withColor(blue).withColor(red)
        assertEquals(25f, pen.strokeSize)
    }

    @Test
    fun widthsFollowTheColourWhateverItsAlpha() {
        val pen = PenSetting(5f, red).withWidth(9f).withColor(blue).withColor(0x80C43D43.toInt())
        assertEquals(9f, pen.strokeSize)
    }

    @Test
    fun eachToolHasItsOwnWidthsForTheSameColour() {
        val settings = ToolDefaults.withDefaults(null)
        val pen = settings.getValue("BALLPEN").withColor(red).withWidth(3f)
        val marker = settings.getValue("MARKER").withColor(red).withWidth(80f)
        assertEquals(3f, pen.withColor(blue).withColor(red).strokeSize)
        assertEquals(80f, marker.withColor(blue).withColor(red).strokeSize)
    }

    @Test
    fun theSliderRangesAreTheOldSizeMenus() {
        assertEquals(2f..50f, ColorWidths.range(Pen.BALLPEN))
        assertEquals(2f..50f, ColorWidths.range(Pen.PENCIL))
        assertEquals(20f..100f, ColorWidths.range(Pen.MARKER))
        assertEquals(20f..100f, ColorWidths.range(Pen.HIGHLIGHTER))
        assertEquals(13f, ColorWidths.snap(Pen.BALLPEN, 12.6f))
        assertEquals(50f, ColorWidths.snap(Pen.BALLPEN, 80f))
        assertEquals(20f, ColorWidths.snap(Pen.MARKER, 2f))
    }

    @Test
    fun onlyTheMostRecentColoursAreRemembered() {
        var pen = PenSetting(5f, 0xFF000000.toInt())
        for (i in 1..ColorWidths.MAX_REMEMBERED + 10) pen = pen.withColor((0xFF shl 24) or i).withWidth(4f)
        assertEquals(ColorWidths.MAX_REMEMBERED, pen.colorWidths.size)
        assertTrue(HexColor.format(ColorWidths.MAX_REMEMBERED + 10) in pen.colorWidths)
    }

    @Test
    fun widthsAreSavedAndDamagedOnesDropped() {
        val pen = ToolDefaults.settings.getValue("BALLPEN").withColor(red).withWidth(3f).withColor(blue)
        val saved = Json.encodeToString(EditorSettings(isToolbarOpen = true, pen = Pen.BALLPEN, penSettings = mapOf("BALLPEN" to pen), mode = Mode.Draw))
        val loaded = ToolDefaults.withDefaults(Json.decodeFromString<EditorSettings>(saved).penSettings).getValue("BALLPEN")
        assertEquals(3f, loaded.colorWidths[ColorWidths.key(red)])
        val damaged = ToolDefaults.withDefaults(mapOf("BALLPEN" to pen.copy(colorWidths = mapOf("#C43D43" to Float.NaN, "#2459C4" to -1f, "#000000" to 7f))))
        assertEquals(mapOf("#000000" to 7f), damaged.getValue("BALLPEN").colorWidths)
    }
}
