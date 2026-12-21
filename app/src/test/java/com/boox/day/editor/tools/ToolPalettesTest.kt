package com.boox.day.editor.tools

import android.app.Application
import com.boox.day.data.datastore.EditorSettingCacheManager.EditorSettings
import com.boox.day.editor.state.Mode
import com.boox.day.editor.utils.Pen
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each tool's own palette (Dec 2026, colour picker redesign stage 6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ToolPalettesTest {

    @Test
    fun eachToolStartsOnItsPalette() {
        val expected = mapOf(
            Pen.BALLPEN to BuiltInPalettes.EVERYDAY,
            Pen.PENCIL to BuiltInPalettes.MONOCHROME,
            Pen.MARKER to BuiltInPalettes.VIBRANT,
            Pen.BRUSH to BuiltInPalettes.EARTH_TONES,
            Pen.HIGHLIGHTER to BuiltInPalettes.HIGHLIGHTER,
            Pen.FOUNTAIN to BuiltInPalettes.EVERYDAY,
            Pen.REDBALLPEN to BuiltInPalettes.EVERYDAY,  // the older coloured ballpoints are the Pen
        )
        for ((pen, palette) in expected) {
            assertEquals(pen.name, palette, ToolPalettes.defaultFor(pen))
            assertEquals(pen.name, palette.id, ToolDefaults.settings.getValue(pen.penName).paletteId)
        }
    }

    @Test
    fun everyToolCanUseEveryPaletteItsOwnFirst() {
        for (pen in Pen.entries) {
            val order = ToolPalettes.orderedFor(pen)
            assertEquals(pen.name, BuiltInPalettes.all.toSet(), order.toSet())
            assertEquals(pen.name, BuiltInPalettes.all.size, order.size)
            assertEquals(pen.name, ToolPalettes.defaultFor(pen), order.first())
        }
        // The Highlighter's light palettes come before the dark ones
        val highlighter = ToolPalettes.orderedFor(Pen.HIGHLIGHTER)
        assertEquals(listOf(BuiltInPalettes.HIGHLIGHTER, BuiltInPalettes.PASTEL), highlighter.take(2))
        assertEquals(BuiltInPalettes.MONOCHROME, highlighter.last())
    }

    @Test
    fun toolsRememberTheirOwnPalettes() {
        // Pen on Pastel, Marker on Earth Tones: saved and loaded, each keeps its own
        val settings = ToolDefaults.withDefaults(null) +
            ("BALLPEN" to ToolDefaults.settings.getValue("BALLPEN").copy(paletteId = "pastel")) +
            ("MARKER" to ToolDefaults.settings.getValue("MARKER").copy(paletteId = "earth_tones"))
        val saved = Json.encodeToString(EditorSettings(isToolbarOpen = true, pen = Pen.BALLPEN, penSettings = settings, mode = Mode.Draw))
        val loaded = ToolDefaults.withDefaults(Json.decodeFromString<EditorSettings>(saved).penSettings)
        assertEquals("pastel", loaded.getValue("BALLPEN").paletteId)
        assertEquals("earth_tones", loaded.getValue("MARKER").paletteId)
        assertEquals("monochrome", loaded.getValue("PENCIL").paletteId)
    }

    @Test
    fun choosingAPaletteKeepsTheToolsColour() {
        val pen = ToolDefaults.settings.getValue("BALLPEN").copy(color = FavouriteColors.BLUE.argb, opacity = 0.6f)
        val changed = pen.copy(paletteId = BuiltInPalettes.VIBRANT.id)  // what the picker saves
        assertEquals(pen.color, changed.color)
        assertEquals(pen.opacity, changed.opacity)
        assertEquals(pen.strokeSize, changed.strokeSize)
    }

    @Test
    fun placeholderPaletteIdsFromEarlierTestBuildsBecomeTheToolsDefault() {
        // 1.1.8-36 to -41 saved "ink", "graphite", "marker" and "highlighter" before palettes existed
        val old = """{"isToolbarOpen":true,"pen":"BALLPEN","penSettings":{
            "BALLPEN":{"strokeSize":5.0,"color":-16776961,"opacity":1.0,"paletteId":"ink"},
            "PENCIL":{"strokeSize":5.0,"color":-16777216,"opacity":1.0,"paletteId":"graphite"},
            "MARKER":{"strokeSize":40.0,"color":-3355444,"opacity":1.0,"paletteId":"marker"},
            "HIGHLIGHTER":{"strokeSize":40.0,"color":-5317,"opacity":1.0,"paletteId":"highlighter"}},"mode":"Draw"}"""
        val loaded = ToolDefaults.withDefaults(Json.decodeFromString<EditorSettings>(old).penSettings)
        assertEquals("everyday", loaded.getValue("BALLPEN").paletteId)
        assertEquals("monochrome", loaded.getValue("PENCIL").paletteId)
        assertEquals("vibrant", loaded.getValue("MARKER").paletteId)
        assertEquals("highlighter", loaded.getValue("HIGHLIGHTER").paletteId)
        assertEquals(-16776961, loaded.getValue("BALLPEN").color)  // colours untouched
    }
}
