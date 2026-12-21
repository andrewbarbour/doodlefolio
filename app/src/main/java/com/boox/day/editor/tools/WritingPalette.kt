package com.boox.day.editor.tools

/**
 * The colour picker's palette (Dec 2026, colour picker redesign stage 4): twelve everyday writing
 * colours, dark enough to read on white, in rainbow order after the neutrals. One palette for now;
 * themes come later. The favourites' five colours are among them, so a favourite is ringed here too.
 */
object WritingPalette {
    val colors: List<NamedColor> = listOf(
        FavouriteColors.BLACK,
        NamedColor("Graphite", 0xFF5F6368.toInt()),
        NamedColor("Brown", 0xFF7B4B2A.toInt()),
        FavouriteColors.RED,
        NamedColor("Orange", 0xFFD35400.toInt()),
        NamedColor("Pink", 0xFFC2185B.toInt()),
        FavouriteColors.PURPLE,
        NamedColor("Navy", 0xFF1B2A6B.toInt()),
        FavouriteColors.BLUE,
        NamedColor("Sky", 0xFF1A88C9.toInt()),
        NamedColor("Teal", 0xFF00796B.toInt()),
        FavouriteColors.GREEN,
    )

    /** The name of [color] if a favourite or palette colour has it (opacity aside), else its hex code. */
    fun nameOf(color: Int, favourites: List<NamedColor> = FavouriteColors.defaults): String =
        (FavouriteColors.matching(color, favourites) ?: FavouriteColors.matching(color, colors))?.name
            ?: "#%06X".format(color and 0xFFFFFF)
}
