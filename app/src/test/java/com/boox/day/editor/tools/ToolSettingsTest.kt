package com.boox.day.editor.tools

import android.app.Application
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.geometry.Offset
import com.boox.day.data.datastore.AppSettings
import com.boox.day.data.datastore.EditorSettingCacheManager.EditorSettings
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.drawing.highlighterInk
import com.boox.day.editor.drawing.markerAlpha
import com.boox.day.editor.state.Mode
import com.boox.day.editor.utils.Pen
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each drawing tool keeps its own settings, and saved strokes keep theirs (Dec 2026, stage 1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ToolSettingsTest {

    private val tools = listOf(Pen.BALLPEN, Pen.PENCIL, Pen.MARKER, Pen.BRUSH, Pen.HIGHLIGHTER, Pen.FOUNTAIN)

    @Test
    fun everyToolStartsWithItsOwnFullSettings() {
        val settings = ToolDefaults.withDefaults(null)
        for (pen in tools) {
            val s = settings.getValue(pen.penName)
            assertEquals(pen.name, 1f, s.opacity)
            assertTrue(pen.name, s.paletteId.isNotBlank())
        }
        assertEquals(Color.BLACK, settings.getValue("BALLPEN").color)
        assertEquals(0xFFFFEB3B.toInt(), settings.getValue("HIGHLIGHTER").color)
        assertEquals(PaletteIds.HIGHLIGHTER, settings.getValue("HIGHLIGHTER").paletteId)
        assertEquals(PaletteIds.GRAPHITE, settings.getValue("PENCIL").paletteId)
    }

    @Test
    fun blueToYellowHighlighterAndBackKeepsThePenBlue() {
        // As Toolbar.onChangeStrokeSetting: one tool's entry changes, the others stay
        var settings = ToolDefaults.withDefaults(null)
        fun change(pen: Pen, edit: (com.boox.day.editor.utils.PenSetting) -> com.boox.day.editor.utils.PenSetting) {
            settings = settings + (pen.penName to edit(settings.getValue(pen.penName)))
        }
        change(Pen.BALLPEN) { it.copy(color = Color.BLUE, strokeSize = 10f, opacity = 0.8f) }
        change(Pen.HIGHLIGHTER) { it.copy(color = Color.YELLOW, strokeSize = 60f) }

        val pen = settings.getValue("BALLPEN")
        assertEquals(Color.BLUE, pen.color)
        assertEquals(10f, pen.strokeSize)
        assertEquals(0.8f, pen.opacity)
        assertEquals(Color.YELLOW, settings.getValue("HIGHLIGHTER").color)
        assertEquals(ToolDefaults.settings.getValue("PENCIL"), settings.getValue("PENCIL"))
    }

    @Test
    fun settingsSurviveSavingAndLoading() {
        val settings = ToolDefaults.withDefaults(null) +
            ("BALLPEN" to ToolDefaults.settings.getValue("BALLPEN").copy(color = Color.BLUE, opacity = 0.5f, paletteId = "mine"))
        val saved = Json.encodeToString(EditorSettings(isToolbarOpen = true, pen = Pen.BALLPEN, penSettings = settings, mode = Mode.Draw))
        val loaded = ToolDefaults.withDefaults(Json.decodeFromString<EditorSettings>(saved).penSettings)
        assertEquals(settings, loaded)
    }

    @Test
    fun settingsSavedByEarlierVersionsStillLoad() {
        // Version 1.1.8-35 and earlier: no opacity or palette
        val old = """{"isToolbarOpen":true,"pen":"MARKER","penSettings":{"BALLPEN":{"strokeSize":10.0,"color":-16776961},
            "MARKER":{"strokeSize":60.0,"color":-3355444}},"mode":"Draw"}"""
        val loaded = ToolDefaults.withDefaults(Json.decodeFromString<EditorSettings>(old).penSettings)
        val pen = loaded.getValue("BALLPEN")
        assertEquals(Color.BLUE, pen.color)
        assertEquals(10f, pen.strokeSize)
        assertEquals(1f, pen.opacity)
        assertEquals(PaletteIds.INK, pen.paletteId)
        assertEquals(PaletteIds.MARKER, loaded.getValue("MARKER").paletteId)
        assertEquals(ToolDefaults.settings.getValue("HIGHLIGHTER"), loaded.getValue("HIGHLIGHTER"))
    }

    @Test
    fun opacityBecomesTheNewStrokesAlpha() {
        val s = ToolDefaults.settings.getValue("BALLPEN").copy(color = Color.BLUE)
        assertEquals(Color.BLUE, s.strokeColor())
        assertEquals(128, Color.alpha(s.copy(opacity = 0.5f).strokeColor()))
        assertEquals(0x0000FF, s.copy(opacity = 0.5f).strokeColor() and 0xFFFFFF)
        assertEquals(13, Color.alpha(s.copy(opacity = 0f).strokeColor()))  // MIN_OPACITY
        assertEquals(255, Color.alpha(s.copy(opacity = Float.NaN).strokeColor()))
        assertEquals(0.05f, ToolDefaults.withDefaults(mapOf("BALLPEN" to s.copy(opacity = -1f))).getValue("BALLPEN").opacity)
    }

    @Test
    fun markerAndHighlighterAtFullOpacityLookAsBefore() {
        assertEquals(100, markerAlpha(Color.LTGRAY))
        fun oldInk(c: Int): Int {
            fun over(v: Int) = 255 - (255 - v) * 100 / 255
            return Color.rgb(over(Color.red(c)), over(Color.green(c)), over(Color.blue(c)))
        }
        for (c in listOf(0xFFFFEB3B.toInt(), Color.BLACK, Color.RED, Color.LTGRAY)) assertEquals(oldInk(c), highlighterInk(c))
        assertEquals(50, markerAlpha(ToolDefaults.settings.getValue("MARKER").copy(opacity = 0.5f).strokeColor()))
    }

    private class AlphaCanvas : Canvas() {
        val alphas = mutableListOf<Int>()
        override fun drawPath(path: Path, paint: Paint) { alphas.add(paint.alpha) }
    }

    private fun stroke(pen: Pen, color: Int) = Stroke(
        size = 10f, pen = pen, color = color, top = 0f, bottom = 50f, left = 0f, right = 50f, pageId = "p",
        points = listOf(StrokePoint(0f, 0f, 2048f), StrokePoint(20f, 20f, 2048f), StrokePoint(50f, 50f, 2048f))
    )

    private fun alphaOf(stroke: Stroke): Int = AlphaCanvas().also { drawStroke(it, stroke, Offset.Zero) }.alphas.single()

    @Test
    fun savedStrokesDrawWithTheirOwnOpacity() {
        GlobalAppSettings.update(AppSettings(version = 1, neoTools = false))
        assertEquals(100, alphaOf(stroke(Pen.MARKER, Color.LTGRAY)))      // the Marker as always
        assertEquals(50, alphaOf(stroke(Pen.MARKER, 0x80CCCCCC.toInt())))
    }
}
