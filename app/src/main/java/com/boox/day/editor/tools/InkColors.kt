package com.boox.day.editor.tools

/** A colour with the name a screen reader says for it. [argb]: opaque. */
data class NamedColor(val name: String, val argb: Int)

/**
 * Colour helpers for the colour tools, and the five writing colours Everyday starts with (once the
 * shared favourites of stage 3; since stage 8 there are no favourites: each tool has its palettes,
 * and can make one of its own, owner, 20 Dec 2026).
 */
object InkColors {
    val BLACK = NamedColor("Black", 0xFF202124.toInt())
    val BLUE = NamedColor("Blue", 0xFF2459C4.toInt())
    val RED = NamedColor("Red", 0xFFC43D43.toInt())
    val GREEN = NamedColor("Green", 0xFF27865B.toInt())
    val PURPLE = NamedColor("Purple", 0xFF9454B5.toInt())

    /** The colour of [colors] a tool's colour is, if any: opacity aside, the same red, green and blue. */
    fun matching(color: Int, colors: List<NamedColor>): NamedColor? =
        colors.firstOrNull { sameColor(it.argb, color) }

    fun sameColor(a: Int, b: Int): Boolean = (a and 0xFFFFFF) == (b and 0xFFFFFF)

    /**
     * Too light to stand out on a white bar without an outline: less than 3 : 1 contrast with white
     * (the WCAG rule for controls), so a relative luminance above 0.3. White, yellow and light grey are.
     */
    fun isLight(color: Int): Boolean {
        fun channel(shift: Int): Double {
            val c = ((color shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0) > 0.3
    }
}
