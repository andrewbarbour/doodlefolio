package com.boox.day.editor.tools

import com.boox.day.editor.utils.Pen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tool tray's list of tools (Dec 2026, colour picker redesign stage 2). */
class DrawingToolsTest {

    @Test
    fun theFiveToolsComeFirstInOrderThenTheFountainPen() {
        assertEquals(
            listOf("Pen", "Pencil", "Marker", "Brush", "Highlighter", "Fountain"),
            DrawingTools.all.map { it.label }
        )
    }

    @Test
    fun everyPenBelongsToATool() {
        for (pen in Pen.entries) assertTrue(pen.name, DrawingTools.forPen(pen) in DrawingTools.all)
    }

    @Test
    fun theOlderColouredBallpointsAreThePen() {
        for (pen in listOf(Pen.REDBALLPEN, Pen.GREENBALLPEN, Pen.BLUEBALLPEN)) {
            assertEquals(DrawingTools.PEN, DrawingTools.forPen(pen))
        }
    }

    @Test
    fun eachToolHasItsOwnPenShapeAndName() {
        val tools = DrawingTools.all
        assertEquals(tools.size, tools.map { it.pen }.toSet().size)
        assertEquals(tools.size, tools.map { it.shape }.toSet().size)
        assertEquals(tools.size, tools.map { it.label }.toSet().size)
        // Each tool picks its own pen back (a pick restores that pen's settings)
        for (tool in tools) assertEquals(tool, DrawingTools.forPen(tool.pen))
    }

    @Test
    fun noToolUsesAnOlderColouredBallpoint() {
        val older = setOf(Pen.REDBALLPEN, Pen.GREENBALLPEN, Pen.BLUEBALLPEN)
        assertTrue(DrawingTools.all.none { it.pen in older })
    }
}
