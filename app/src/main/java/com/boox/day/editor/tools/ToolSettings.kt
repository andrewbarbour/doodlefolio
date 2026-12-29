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

    /**
     * The settings each tool starts with (the same colours and widths as before Dec 2026) and its
     * palette (stage 6). The Highlighter's 100% opacity is its built-in see-through shade, about 39%
     * of the colour (markerAlpha), drawn with the darken blend so writing under it stays dark.
     */
    val settings: Map<String, PenSetting> = mapOf(
        Pen.BALLPEN to PenSetting(5f, Color.BLACK, 1f, ToolPalettes.defaultFor(Pen.BALLPEN).id),
        Pen.REDBALLPEN to PenSetting(5f, Color.RED, 1f, ToolPalettes.defaultFor(Pen.REDBALLPEN).id),
        Pen.BLUEBALLPEN to PenSetting(5f, Color.BLUE, 1f, ToolPalettes.defaultFor(Pen.BLUEBALLPEN).id),
        Pen.GREENBALLPEN to PenSetting(5f, Color.GREEN, 1f, ToolPalettes.defaultFor(Pen.GREENBALLPEN).id),
        Pen.FOUNTAIN to PenSetting(5f, Color.BLACK, 1f, ToolPalettes.defaultFor(Pen.FOUNTAIN).id),
        Pen.PENCIL to PenSetting(5f, Color.BLACK, 1f, ToolPalettes.defaultFor(Pen.PENCIL).id),
        Pen.BRUSH to PenSetting(5f, Color.BLACK, 1f, ToolPalettes.defaultFor(Pen.BRUSH).id),
        Pen.MARKER to PenSetting(40f, Color.LTGRAY, 1f, ToolPalettes.defaultFor(Pen.MARKER).id),
        Pen.HIGHLIGHTER to PenSetting(40f, 0xFFFFEB3B.toInt(), 1f, ToolPalettes.defaultFor(Pen.HIGHLIGHTER).id),
    ).mapKeys { it.key.penName }

    /** The palette a tool starts with. */
    fun paletteFor(penName: String): String =
        settings[penName]?.paletteId ?: BuiltInPalettes.default.id

    /**
     * Saved settings over the defaults. A tool missing from [saved] gets its defaults, and settings
     * saved before Dec 2026 get the tool's palette and a valid opacity.
     */
    fun withDefaults(saved: Map<String, PenSetting>?): Map<String, PenSetting> =
        settings + (saved ?: emptyMap()).mapValues { (penName, setting) -> setting.normalized(penName) }

    /**
     * Palette ids stage 1 saved before there were palettes (1.1.8-36 to -41). Never a choice of the
     * user's, so they become the tool's default palette. ("highlighter" is a real palette's id now.)
     */
    private val PLACEHOLDER_PALETTE_IDS = setOf("", "ink", "graphite", "marker")

    private fun PenSetting.normalized(penName: String): PenSetting = copy(
        opacity = if (opacity.isFinite()) opacity.coerceIn(MIN_OPACITY, 1f) else 1f,
        paletteId = if (paletteId.isBlank() || paletteId in PLACEHOLDER_PALETTE_IDS) paletteFor(penName) else paletteId,
        variation = if (variation.isFinite()) variation.coerceIn(0f, 1f) else NibUse.NORMAL_VARIATION,
        // Widths that make no sense (damaged settings) are dropped: the colour gets the tool's width
        colorWidths = colorWidths.filterValues { it.isFinite() && it > 0f }
    )
}

/**
 * Which palette each drawing tool opens on, and the order the picker lists the palettes in for it
 * (Dec 2026, colour picker redesign stage 6). Every palette stays available to every tool; the
 * order only puts the likeliest first. Each tool remembers its own last palette in
 * [PenSetting.paletteId]; these are where it starts.
 */
object ToolPalettes {
    private val byShape: Map<ToolShape, List<ColorPalette>> = with(BuiltInPalettes) {
        mapOf(
            ToolShape.PEN to listOf(EVERYDAY, PROFESSIONAL, COLOURED_PENCIL, VIBRANT, EARTH_TONES, MONOCHROME, PASTEL, HIGHLIGHTER),
            ToolShape.FOUNTAIN_PEN to listOf(EVERYDAY, PROFESSIONAL, EARTH_TONES, COLOURED_PENCIL, MONOCHROME, VIBRANT, PASTEL, HIGHLIGHTER),
            ToolShape.PENCIL to listOf(MONOCHROME, COLOURED_PENCIL, EVERYDAY, EARTH_TONES, PROFESSIONAL, PASTEL, VIBRANT, HIGHLIGHTER),
            ToolShape.MARKER to listOf(VIBRANT, EVERYDAY, PASTEL, PROFESSIONAL, EARTH_TONES, COLOURED_PENCIL, MONOCHROME, HIGHLIGHTER),
            ToolShape.BRUSH to listOf(EARTH_TONES, VIBRANT, PASTEL, COLOURED_PENCIL, EVERYDAY, MONOCHROME, PROFESSIONAL, HIGHLIGHTER),
            ToolShape.HIGHLIGHTER to listOf(HIGHLIGHTER, PASTEL, VIBRANT, EVERYDAY, EARTH_TONES, COLOURED_PENCIL, PROFESSIONAL, MONOCHROME),
        )
    }

    /** Every built-in palette, the most fitting for [pen] first. */
    fun orderedFor(pen: Pen): List<ColorPalette> {
        val preferred = byShape[DrawingTools.forPen(pen).shape].orEmpty()
        return preferred + BuiltInPalettes.all.filterNot { it in preferred }
    }

    /** What [pen]'s picker lists: [orderedFor], each palette as [pen] has [edits] of it (stage 8). */
    fun listFor(pen: Pen, edits: Map<String, ColorPalette>): List<ColorPalette> =
        orderedFor(pen).map { edits[it.id] ?: it }

    /** The palette a tool starts with: the first in its order. */
    fun defaultFor(pen: Pen): ColorPalette = orderedFor(pen).first()

    /**
     * The palette [pen] shows for its saved [paletteId], with its [edits]; for an unknown id (one
     * from a newer version, or test build 1.1.8-45's "My" palettes), its default.
     */
    fun resolve(pen: Pen, paletteId: String, edits: Map<String, ColorPalette>): ColorPalette {
        val list = listFor(pen, edits)
        return list.firstOrNull { it.id == paletteId } ?: list.first()
    }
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
