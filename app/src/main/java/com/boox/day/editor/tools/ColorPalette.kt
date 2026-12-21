package com.boox.day.editor.tools

/**
 * A palette of colours for the colour picker (Dec 2026, colour picker redesign stage 5).
 * [id]: stable, saved with each tool's settings; never rename one. [builtIn]: one of
 * [BuiltInPalettes]. [edited]: a built-in palette whose colours a tool has changed (stage 8, owner,
 * 21 Dec 2026): same id and name, the tool's own colours (PaletteEdits).
 * [colors]: [SIZE] of them, in order; all of them are on the toolbar while the palette is the
 * tool's (owner, 20 Dec 2026).
 */
data class ColorPalette(
    val id: String,
    val name: String,
    val description: String? = null,
    val colors: List<NamedColor>,
    val builtIn: Boolean = true,
    val edited: Boolean = false,
) {
    companion object {
        /** Colours in a palette (owner, 20 Dec 2026): every one fits on the toolbar. */
        const val SIZE = 8
    }
}

private fun c(name: String, argb: Long) = NamedColor(name, argb.toInt())

/**
 * The palettes that come with the app. To add one: define it here and put it in [all], in the
 * order the picker shows them. [ColorPalette.SIZE] colours each, in the order of the toolbar.
 */
object BuiltInPalettes {

    val EVERYDAY = ColorPalette(
        id = "everyday",
        name = "Everyday",
        description = "Standard writing colours",
        colors = listOf(
            InkColors.BLACK, InkColors.BLUE, InkColors.RED, InkColors.GREEN,
            InkColors.PURPLE, c("Orange", 0xFFD35400), c("Teal", 0xFF00796B), c("Brown", 0xFF7B4B2A),
        )
    )

    val PROFESSIONAL = ColorPalette(
        id = "professional",
        name = "Professional",
        description = "Understated colours for meetings and reviews",
        colors = listOf(
            c("Charcoal", 0xFF2E3440), c("Navy", 0xFF1F3A5F), c("Teal", 0xFF2F6F6A), c("Burgundy", 0xFF7A2E3A),
            c("Forest", 0xFF2E5E3E), c("Slate", 0xFF4C566A), c("Steel blue", 0xFF3B6E8F), c("Plum", 0xFF5D3F6A),
        )
    )

    val PASTEL = ColorPalette(
        id = "pastel",
        name = "Pastel",
        description = "Soft, muted colours",
        colors = listOf(
            c("Rose", 0xFFF4A6B7), c("Peach", 0xFFF8C4A4), c("Butter", 0xFFF6E3A1), c("Mint", 0xFFB8E2C8),
            c("Aqua", 0xFFA8DCE0), c("Powder blue", 0xFFAFCBEF), c("Lavender", 0xFFD3BDEB), c("Lilac", 0xFFE5C3E3),
        )
    )

    val EARTH_TONES = ColorPalette(
        id = "earth_tones",
        name = "Earth Tones",
        description = "Warm, natural colours",
        colors = listOf(
            c("Espresso", 0xFF3E2A1E), c("Rust", 0xFF8B3A1E), c("Terracotta", 0xFFC4663F), c("Ochre", 0xFFC89B3C),
            c("Moss", 0xFF556B2F), c("Olive", 0xFF6B6B2F), c("Sage", 0xFF7D8F69), c("Sand", 0xFFC2A878),
        )
    )

    val VIBRANT = ColorPalette(
        id = "vibrant",
        name = "Vibrant",
        description = "Saturated colours for brainstorming and diagrams",
        colors = listOf(
            c("Red", 0xFFE53935), c("Orange", 0xFFFB8C00), c("Yellow", 0xFFFDD835), c("Green", 0xFF43A047),
            c("Teal", 0xFF00897B), c("Blue", 0xFF1E88E5), c("Purple", 0xFF8E24AA), c("Magenta", 0xFFD81B60),
        )
    )

    val MONOCHROME = ColorPalette(
        id = "monochrome",
        name = "Monochrome",
        description = "Black, white and shades of grey",
        colors = listOf(
            c("Black", 0xFF000000), c("Charcoal", 0xFF333333), c("Dark grey", 0xFF4D4D4D), c("Grey 50", 0xFF808080),
            c("Grey 40", 0xFF999999), c("Light grey", 0xFFCCCCCC), c("Silver", 0xFFE0E0E0), c("White", 0xFFFFFFFF),
        )
    )

    val HIGHLIGHTER = ColorPalette(
        id = "highlighter",
        name = "Highlighter",
        description = "Light colours for highlighting",
        colors = listOf(
            c("Yellow", 0xFFFFEB3B), c("Orange", 0xFFFFB74D), c("Pink", 0xFFF48FB1), c("Lime", 0xFFC5E1A5),
            c("Green", 0xFFA5D6A7), c("Aqua", 0xFF80DEEA), c("Blue", 0xFF90CAF9), c("Lavender", 0xFFCE93D8),
        )
    )

    val COLOURED_PENCIL = ColorPalette(
        id = "coloured_pencil",
        name = "Coloured Pencil",
        description = "Muted, natural coloured-pencil tones",
        colors = listOf(
            c("Graphite", 0xFF4A4A4A), c("Vermilion", 0xFFC2453A), c("Burnt orange", 0xFFC26A3A), c("Ochre", 0xFFC9A24A),
            c("Sap green", 0xFF6B8E3A), c("Cerulean", 0xFF4A7FA8), c("Prussian blue", 0xFF2F4F6F), c("Violet", 0xFF6E4C8A),
        )
    )

    /** In the order the picker shows them. */
    val all: List<ColorPalette> = listOf(
        EVERYDAY, PROFESSIONAL, PASTEL, EARTH_TONES, VIBRANT, MONOCHROME, HIGHLIGHTER, COLOURED_PENCIL
    )

    val default: ColorPalette get() = EVERYDAY

    /** The palette with [id]; the default one for an unknown or missing id (say, from a newer version). */
    fun byId(id: String?): ColorPalette = all.firstOrNull { it.id == id } ?: default

    /**
     * The name of [color] (opacity aside): from [preferred] first, then any
     * built-in palette; else its hex code.
     */
    fun nameOf(color: Int, preferred: ColorPalette? = null): String =
        (listOfNotNull(preferred?.colors) + all.map { it.colors })
            .firstNotNullOfOrNull { InkColors.matching(color, it) }?.name
            ?: "#%06X".format(color and 0xFFFFFF)
}
