package com.boox.day.editor.tools

import android.graphics.Color
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import kotlin.math.roundToInt

/**
 * Settings for each drawing tool (Dec 2026, colour picker redesign stage 1).
 *
 * Every [Pen] keeps its own [PenSetting]: colour, width, opacity and palette. Choosing a tool
 * restores its last settings, and changing one tool never touches another. A saved stroke keeps
 * the colour, width and opacity it was drawn with: these settings only shape new strokes.
 *
 * Tools in the redesign and their pens: Pen = [Pen.BALLPEN], Pencil, Marker, Brush, Highlighter,
 * plus the Fountain pen. The red, green and blue ballpoints are kept for older settings and notes.
 */
object ToolDefaults {
    /** Lowest opacity a tool can have: fainter ink would be lost on the page. */
    const val MIN_OPACITY = 0.05f

    /** The settings each tool starts with (the same colours and widths as before Dec 2026). */
    val settings: Map<String, PenSetting> = mapOf(
        Pen.BALLPEN to PenSetting(5f, Color.BLACK, 1f, PaletteIds.INK),
        Pen.REDBALLPEN to PenSetting(5f, Color.RED, 1f, PaletteIds.INK),
        Pen.BLUEBALLPEN to PenSetting(5f, Color.BLUE, 1f, PaletteIds.INK),
        Pen.GREENBALLPEN to PenSetting(5f, Color.GREEN, 1f, PaletteIds.INK),
        Pen.FOUNTAIN to PenSetting(5f, Color.BLACK, 1f, PaletteIds.INK),
        Pen.PENCIL to PenSetting(5f, Color.BLACK, 1f, PaletteIds.GRAPHITE),
        Pen.BRUSH to PenSetting(5f, Color.BLACK, 1f, PaletteIds.INK),
        Pen.MARKER to PenSetting(40f, Color.LTGRAY, 1f, PaletteIds.MARKER),
        Pen.HIGHLIGHTER to PenSetting(40f, 0xFFFFEB3B.toInt(), 1f, PaletteIds.HIGHLIGHTER),
    ).mapKeys { it.key.penName }

    /** The palette a tool starts with. */
    fun paletteFor(penName: String): String = settings[penName]?.paletteId ?: PaletteIds.INK

    /**
     * Saved settings over the defaults. A tool missing from [saved] gets its defaults, and settings
     * saved before Dec 2026 get the tool's palette and a valid opacity.
     */
    fun withDefaults(saved: Map<String, PenSetting>?): Map<String, PenSetting> =
        settings + (saved ?: emptyMap()).mapValues { (penName, setting) -> setting.normalized(penName) }

    private fun PenSetting.normalized(penName: String): PenSetting = copy(
        opacity = if (opacity.isFinite()) opacity.coerceIn(MIN_OPACITY, 1f) else 1f,
        paletteId = paletteId.ifBlank { paletteFor(penName) }
    )
}

/** Palette identifiers. The palettes themselves arrive in a later stage. */
object PaletteIds {
    const val INK = "ink"
    const val GRAPHITE = "graphite"
    const val MARKER = "marker"
    const val HIGHLIGHTER = "highlighter"
}

/**
 * The colour a new stroke is saved with: the tool's colour, with its opacity as the alpha. For the
 * Marker and Highlighter this alpha scales their built-in see-through look (markerAlpha), so 100%
 * keeps the look they always had.
 */
fun PenSetting.strokeColor(): Int {
    val o = if (opacity.isFinite()) opacity.coerceIn(ToolDefaults.MIN_OPACITY, 1f) else 1f
    val alpha = (Color.alpha(color) * o).roundToInt().coerceIn(0, 255)
    return (color and 0x00FFFFFF) or (alpha shl 24)
}
