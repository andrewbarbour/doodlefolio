package com.boox.day.editor.utils


import com.onyx.android.sdk.pen.style.StrokeStyle
import kotlinx.serialization.Serializable


enum class Pen(val penName: String) {
    BALLPEN("BALLPEN"),
    REDBALLPEN("REDBALLPEN"),
    GREENBALLPEN("GREENBALLPEN"),
    BLUEBALLPEN("BLUEBALLPEN"),
    PENCIL("PENCIL"),
    BRUSH("BRUSH"),
    MARKER("MARKER"),
    FOUNTAIN("FOUNTAIN"),
    /** Like the Marker, but overlapping strokes keep one shade (Dec 2026): see drawHighlighterStroke. */
    HIGHLIGHTER("HIGHLIGHTER"),
    /**
     * A line written with the Fountain pen's nib (Dec 2026): its points hold the ink's width instead of
     * the pressure (editor/tools/FountainNib.kt). Only saved strokes have it; the tool is [FOUNTAIN],
     * and strokes saved as FOUNTAIN keep the look they had.
     */
    FOUNTAIN_NIB("FOUNTAIN_NIB");

    companion object {
        fun fromString(name: String?): Pen {
            return entries.find { it.penName.equals(name, ignoreCase = true) } ?: BALLPEN
        }
    }
}

fun penToStroke(pen: Pen): Int {
    return when (pen) {
        Pen.BALLPEN -> StrokeStyle.PENCIL
        Pen.REDBALLPEN -> StrokeStyle.PENCIL
        Pen.GREENBALLPEN -> StrokeStyle.PENCIL
        Pen.BLUEBALLPEN -> StrokeStyle.PENCIL
        Pen.PENCIL -> StrokeStyle.CHARCOAL
        Pen.BRUSH -> StrokeStyle.NEO_BRUSH
        Pen.MARKER -> StrokeStyle.MARKER
        Pen.FOUNTAIN, Pen.FOUNTAIN_NIB -> StrokeStyle.FOUNTAIN
        Pen.HIGHLIGHTER -> StrokeStyle.MARKER
    }
}


/**
 * One drawing tool's settings, kept separately for each [Pen] and saved with the editor settings.
 * [color]: the chosen colour, opaque. [opacity]: 0.05 to 1, applied to new strokes only (see
 * com.boox.day.editor.tools.strokeColor). [paletteId]: the colour palette the tool shows; blank in
 * settings saved before Dec 2026, filled in by ToolDefaults.withDefaults. [colorWidths]: the width
 * last used with each colour, by "#RRGGBB" (colour picker redesign stage 9): choosing a colour
 * brings its width back (com.boox.day.editor.tools.withColor). [nib] (a FountainNib's name) and
 * [variation] (0 to 1, how much the line varies) are the Fountain pen's. The new fields have defaults, so
 * settings saved by earlier versions still load.
 */
@Serializable
data class PenSetting(
    var strokeSize: Float,
    //TODO: Rename to strokeColor
    var color: Int,
    var opacity: Float = 1f,
    var paletteId: String = "",
    var colorWidths: Map<String, Float> = emptyMap(),
    var nib: String = "MEDIUM",
    var variation: Float = 0.5f
)

typealias NamedSettings = Map<String, PenSetting>
/** The Marker and the Highlighter: wide see-through bands over the writing, never erasing or crossing out. */
val Pen.isWideMarker: Boolean get() = this == Pen.MARKER || this == Pen.HIGHLIGHTER
