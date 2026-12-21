package com.boox.day.editor.tools

import com.boox.day.editor.utils.Pen

/**
 * A tool's changes to a palette's colours (Dec 2026, colour picker redesign stage 8; owner,
 * 21 Dec 2026). Any palette can be edited, colour by colour, and each tool keeps its own edits of
 * each palette: the Pen's Everyday can differ from the Fountain pen's. An edited palette keeps its
 * id and name, so the tool still "uses Everyday"; Reset brings the original colours back. The red,
 * green and blue ballpoints share the Pen's edits. Strokes keep the colours they were drawn in, so
 * edits never change the page.
 *
 * Plain data; where edits are kept is CustomPaletteStore's business.
 */
object PaletteEdits {

    /** Whose edits: one key per drawing tool, the older coloured ballpoints being the Pen. */
    fun toolKey(pen: Pen): String = DrawingTools.forPen(pen).pen.penName.lowercase()

    /** [palette] (original or already edited) with colour [index] changed to [argb], made opaque. */
    fun withColor(palette: ColorPalette, index: Int, argb: Int): ColorPalette {
        val colors = palette.colors.map { it.argb }.toMutableList()
        if (index in colors.indices) colors[index] = argb or (0xFF shl 24)
        return edited(original(palette), colors)
    }

    /**
     * [original] with [colors] in place of its own; the original itself when they are the same
     * (edits changed back are no edits).
     */
    fun edited(original: ColorPalette, colors: List<Int>): ColorPalette {
        if (colors.map { it and 0xFFFFFF } == original.colors.map { it.argb and 0xFFFFFF }) return original
        return original.copy(
            colors = colors.map { NamedColor(BuiltInPalettes.nameOf(it, original), it or (0xFF shl 24)) },
            edited = true,
        )
    }

    /** The built-in palette [palette] was edited from. */
    fun original(palette: ColorPalette): ColorPalette = BuiltInPalettes.all.firstOrNull { it.id == palette.id } ?: palette

    /** What the store saves: the colours as hex codes. */
    fun encode(palette: ColorPalette): String = palette.colors.joinToString(",") { HexColor.format(it.argb) }

    /** [original] with the colours [text] holds; null if it is damaged or not [ColorPalette.SIZE] colours. */
    fun decode(original: ColorPalette, text: String?): ColorPalette? {
        val colors = text?.split(",")?.map { HexColor.parse(it) ?: return null } ?: return null
        if (colors.size != ColorPalette.SIZE) return null
        return edited(original, colors)
    }
}
