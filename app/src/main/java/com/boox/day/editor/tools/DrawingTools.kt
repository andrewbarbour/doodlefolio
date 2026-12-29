package com.boox.day.editor.tools

import com.boox.day.editor.utils.Pen

/** What a tool looks like in the tool tray: one illustration for each kind of instrument. */
enum class ToolShape { PEN, PENCIL, MARKER, BRUSH, HIGHLIGHTER, FOUNTAIN_PEN }

/** One drawing tool the tool tray offers: the [pen] it draws with, its [label] and [shape]. */
data class DrawingTool(val pen: Pen, val label: String, val shape: ToolShape)

/**
 * The drawing tools, in the order the tool tray shows them (Dec 2026, colour picker redesign
 * stage 2). A new tool is one more entry here, once the drawing engine has a [Pen] for it.
 *
 * Every tool here draws with the engine's own pen. The red, green and blue ballpoints are not
 * tools of their own: they are the Pen in an older form, kept so notes and settings still work.
 */
object DrawingTools {
    val PEN = DrawingTool(Pen.BALLPEN, "Pen", ToolShape.PEN)
    val PENCIL = DrawingTool(Pen.PENCIL, "Pencil", ToolShape.PENCIL)
    val MARKER = DrawingTool(Pen.MARKER, "Marker", ToolShape.MARKER)
    val BRUSH = DrawingTool(Pen.BRUSH, "Brush", ToolShape.BRUSH)
    val HIGHLIGHTER = DrawingTool(Pen.HIGHLIGHTER, "Highlighter", ToolShape.HIGHLIGHTER)
    val FOUNTAIN_PEN = DrawingTool(Pen.FOUNTAIN, "Fountain", ToolShape.FOUNTAIN_PEN)

    val all: List<DrawingTool> = listOf(PEN, PENCIL, MARKER, BRUSH, HIGHLIGHTER, FOUNTAIN_PEN)

    /** The tool a pen belongs to: the older coloured ballpoints are the Pen. */
    fun forPen(pen: Pen): DrawingTool = when (pen) {
        Pen.BALLPEN, Pen.REDBALLPEN, Pen.GREENBALLPEN, Pen.BLUEBALLPEN -> PEN
        Pen.PENCIL -> PENCIL
        Pen.MARKER -> MARKER
        Pen.BRUSH -> BRUSH
        Pen.HIGHLIGHTER -> HIGHLIGHTER
        Pen.FOUNTAIN, Pen.FOUNTAIN_NIB -> FOUNTAIN_PEN
    }
}
