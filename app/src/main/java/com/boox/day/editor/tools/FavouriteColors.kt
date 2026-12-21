package com.boox.day.editor.tools

/** A colour with the name a screen reader says for it. [argb]: opaque. */
data class NamedColor(val name: String, val argb: Int)

/**
 * The favourite colours on the toolbar (Dec 2026, colour picker redesign stage 3): one set shared
 * by every drawing tool. A tap gives the tool in hand that colour; its strokes already on the page
 * keep theirs. Fixed for now: choosing and saving your own favourites comes in a later stage.
 */
object FavouriteColors {
    val BLACK = NamedColor("Black", 0xFF202124.toInt())
    val BLUE = NamedColor("Blue", 0xFF2459C4.toInt())
    val RED = NamedColor("Red", 0xFFC43D43.toInt())
    val GREEN = NamedColor("Green", 0xFF27865B.toInt())
    val PURPLE = NamedColor("Purple", 0xFF9454B5.toInt())

    val defaults: List<NamedColor> = listOf(BLACK, BLUE, RED, GREEN, PURPLE)

    /** The favourite a tool's colour is, if any: opacity aside, the same red, green and blue. */
    fun matching(color: Int, favourites: List<NamedColor> = defaults): NamedColor? =
        favourites.firstOrNull { sameColor(it.argb, color) }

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
