package com.boox.day.editor.ui.toolbar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.boox.day.editor.tools.ToolShape

/**
 * Illustrations of the drawing tools for the tool tray (Dec 2026, colour picker redesign stage 2):
 * each instrument standing upright, tip down, drawn as the physical object. The parts that carry
 * ink (tip, lead, bristles, band) take the tool's current colour, so the tray shows each tool as
 * it will write.
 *
 * Drawn in a 20 × 80 box. Light parts get a thin outline so they read on a white page.
 */
internal object ToolIllustrations {
    const val VIEW_WIDTH = 20f
    const val VIEW_HEIGHT = 80f

    private val DARK = Color(0xFF2E2E2E)
    private val MID = Color(0xFF6B6B6B)
    private val METAL = Color(0xFFC4C4C4)
    private val LIGHT = Color(0xFFF0F0F0)
    private val WOOD = Color(0xFFE8C9A0)
    private val HANDLE = Color(0xFF7A5230)
    private val ERASER = Color(0xFFE59A9A)
    private val OUTLINE = Color(0xFF5A5A5A)
    private val SHINE = Color(0x40FFFFFF)

    fun build(shape: ToolShape, ink: Color): ImageVector =
        ImageVector.Builder(
            name = "tool_${shape.name.lowercase()}",
            defaultWidth = 20.dp, defaultHeight = 80.dp,
            viewportWidth = VIEW_WIDTH, viewportHeight = VIEW_HEIGHT
        ).apply {
            fun part(path: String, fill: Color, outline: Boolean = false) {
                addPath(
                    pathData = addPathNodes(path),
                    fill = SolidColor(fill),
                    stroke = if (outline) SolidColor(OUTLINE) else null,
                    strokeLineWidth = if (outline) 0.6f else 0f
                )
            }
            when (shape) {
                ToolShape.PEN -> {
                    part("M6,12 Q6,5 10,5 Q14,5 14,12 L14,58 L6,58 Z", DARK)
                    part("M6,49 L14,49 L14,53 L6,53 Z", ink, outline = true)
                    part("M13.2,9 L15.2,9 L15.2,32 Q14.2,34 13.2,32 Z", METAL, outline = true)
                    part("M6.5,58 L13.5,58 L13.5,66 L6.5,66 Z", MID)
                    part("M6.5,66 L13.5,66 L10.9,76 L9.1,76 Z", METAL, outline = true)
                    part("M9.1,76 L10.9,76 L10,79 Z", ink)
                }
                ToolShape.FOUNTAIN_PEN -> {
                    part("M6.5,13 Q6.5,4 10,4 Q13.5,4 13.5,13 L13.5,52 L6.5,52 Z", DARK)
                    part("M13,8 L14.8,8 L14.8,30 Q13.9,32 13,30 Z", METAL, outline = true)
                    part("M6.5,46 L13.5,46 L13.5,50 L6.5,50 Z", ink, outline = true)
                    part("M7,52 L13,52 L12.2,61 L7.8,61 Z", MID)
                    part("M7.4,61 L12.6,61 Q12.6,68 10,79 Q7.4,68 7.4,61 Z", METAL, outline = true)
                    part("M9.75,65 L10.25,65 L10.15,76 L9.85,76 Z", DARK)
                    part("M9.4,76 L10.6,76 L10,79 Z", ink)
                }
                ToolShape.PENCIL -> {
                    part("M6.5,9 Q6.5,4 10,4 Q13.5,4 13.5,9 L13.5,11 L6.5,11 Z", ERASER, outline = true)
                    part("M6.3,11 L13.7,11 L13.7,17 L6.3,17 Z", METAL, outline = true)
                    part("M6.5,17 L13.5,17 L13.5,60 L6.5,60 Z", ink, outline = true)
                    part("M9.2,17 L10.8,17 L10.8,60 L9.2,60 Z", SHINE)
                    part("M6.5,60 L13.5,60 L11.3,71 L8.7,71 Z", WOOD, outline = true)
                    part("M8.7,71 L11.3,71 L10,78 Z", ink)
                }
                ToolShape.MARKER -> {
                    part("M4.5,13 Q4.5,6 10,6 Q15.5,6 15.5,13 L15.5,56 L4.5,56 Z", LIGHT, outline = true)
                    part("M4.5,14 L15.5,14 L15.5,22 L4.5,22 Z", ink, outline = true)
                    part("M5.2,56 L14.8,56 L12.8,64 L7.2,64 Z", MID)
                    part("M7.8,64 L12.2,64 L11.6,72 Q10,75.5 8.4,72 Z", ink, outline = true)
                }
                ToolShape.HIGHLIGHTER -> {
                    part("M3.5,12 Q3.5,6 8,6 L12,6 Q16.5,6 16.5,12 L16.5,54 L3.5,54 Z", ink, outline = true)
                    part("M5.2,10 L7,10 L7,50 L5.2,50 Z", SHINE)
                    part("M4,54 L16,54 L14,62 L6,62 Z", MID)
                    part("M7,62 L13,62 L13,69 L7,74 Z", ink, outline = true)
                }
                ToolShape.BRUSH -> {
                    part("M8.6,4 Q10,2.5 11.4,4 L12.8,46 L7.2,46 Z", HANDLE)
                    part("M7,46 L13,46 L13,57 L7,57 Z", METAL, outline = true)
                    part("M7,49 L13,49 L13,50.2 L7,50.2 Z", MID)
                    part("M7,57 L13,57 Q14.2,66 10,79 Q5.8,66 7,57 Z", ink, outline = true)
                }
            }
        }.build()
}
