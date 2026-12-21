package com.boox.day.editor.tools

import com.boox.day.editor.utils.Pen

/**
 * Each drawing tool's own palette (Dec 2026, colour picker redesign stage 8; owner, 20 Dec 2026):
 * at most one per tool, made from a palette the tool can use and then edited colour by colour. Only
 * its tool lists it. The red, green and blue ballpoints share the Pen's. Strokes keep the colours
 * they were drawn in, so editing or deleting a palette never changes the page.
 *
 * Plain data; where it is kept is CustomPaletteStore's business.
 */
object CustomPalettes {
    private const val PREFIX = "custom_"

    /** The id of [pen]'s own palette, also what the tool's settings save when it is chosen. */
    fun idFor(pen: Pen): String = PREFIX + DrawingTools.forPen(pen).pen.penName.lowercase()

    fun isCustom(paletteId: String): Boolean = paletteId.startsWith(PREFIX)

    fun nameFor(pen: Pen): String = "My ${DrawingTools.forPen(pen).label}"

    /** [pen]'s own palette, starting as a copy of [from]'s colours. */
    fun create(pen: Pen, from: ColorPalette): ColorPalette =
        build(pen, from.colors.map { it.argb }, basedOn = from.name)

    /** [palette] with colour [index] changed to [argb] (made opaque); the others as they were. */
    fun withColor(pen: Pen, palette: ColorPalette, index: Int, argb: Int): ColorPalette {
        val colors = palette.colors.map { it.argb }.toMutableList()
        if (index in colors.indices) colors[index] = argb or (0xFF shl 24)
        return build(pen, colors, basedOn(palette))
    }

    /** What the store saves: what it was made from, then the colours as hex codes. */
    fun encode(palette: ColorPalette): String =
        basedOn(palette) + SEPARATOR + palette.colors.joinToString(",") { HexColor.format(it.argb) }

    /** [pen]'s palette from [text] as [encode] wrote it; null if it is damaged or not eight colours. */
    fun decode(pen: Pen, text: String?): ColorPalette? {
        val parts = text?.split(SEPARATOR, limit = 2)?.takeIf { it.size == 2 } ?: return null
        val colors = parts[1].split(",").map { HexColor.parse(it) ?: return null }
        if (colors.size != ColorPalette.SIZE) return null
        return build(pen, colors, parts[0])
    }

    private fun build(pen: Pen, colors: List<Int>, basedOn: String): ColorPalette {
        val base = BuiltInPalettes.all.firstOrNull { it.name == basedOn }
        return ColorPalette(
            id = idFor(pen),
            name = nameFor(pen),
            description = "Your own, made from $basedOn",
            colors = colors.map { NamedColor(BuiltInPalettes.nameOf(it, base), it or (0xFF shl 24)) },
            builtIn = false,
        )
    }

    private fun basedOn(palette: ColorPalette): String =
        palette.description?.removePrefix("Your own, made from ")?.takeIf { it != palette.description } ?: palette.name

    private const val SEPARATOR = ";"
}
