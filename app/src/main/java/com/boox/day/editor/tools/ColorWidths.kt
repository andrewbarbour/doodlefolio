package com.boox.day.editor.tools

import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import com.boox.day.editor.utils.isWideMarker
import kotlin.math.roundToInt

/**
 * A width for each colour of each tool (Dec 2026, colour picker redesign stage 9; owner,
 * 21 Dec 2026). The tool remembers the width it last drew each colour with, in
 * [PenSetting.colorWidths]: choosing a colour brings its width back, and a colour never used
 * before starts at the tool's current width. Widths follow the colour itself, not its place in a
 * palette. Strokes keep the width they were drawn with.
 */
object ColorWidths {
    /** Colours a tool remembers widths for; the ones used longest ago are forgotten first. */
    const val MAX_REMEMBERED = 64

    /** The width slider's range for [pen]: the old size menu's, 2 to 50 px, and 20 to 100 for the Marker and Highlighter. */
    fun range(pen: Pen): ClosedFloatingPointRange<Float> = if (pen.isWideMarker) 20f..100f else 2f..50f

    /** A width from the slider: a whole pixel, in [pen]'s range. */
    fun snap(pen: Pen, width: Float): Float {
        val r = range(pen)
        return width.roundToInt().toFloat().coerceIn(r.start, r.endInclusive)
    }

    fun key(argb: Int): String = HexColor.format(argb)

    /** The width [setting]'s tool would draw [argb] with. */
    fun widthFor(setting: PenSetting, argb: Int): Float = setting.colorWidths[key(argb)] ?: setting.strokeSize

    internal fun remember(widths: Map<String, Float>, argb: Int, width: Float): Map<String, Float> {
        val k = key(argb)
        val updated = LinkedHashMap(widths).apply { remove(k); put(k, width) }  // most recent last
        while (updated.size > MAX_REMEMBERED) updated.remove(updated.keys.first())
        return updated
    }
}

/**
 * The tool with colour [argb]: at the width it last drew [argb] with, else at its current width.
 * The colour it had keeps the width it had. Opacity and palette stay.
 */
fun PenSetting.withColor(argb: Int): PenSetting {
    val kept = ColorWidths.remember(colorWidths, color, strokeSize)
    return copy(color = argb, strokeSize = kept[ColorWidths.key(argb)] ?: strokeSize, colorWidths = kept)
}

/** The tool at [width], remembered for its colour. */
fun PenSetting.withWidth(width: Float): PenSetting =
    copy(strokeSize = width, colorWidths = ColorWidths.remember(colorWidths, color, width))
