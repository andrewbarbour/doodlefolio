package com.boox.day.editor.tools

/**
 * A palette of colours for the colour picker (Dec 2026, colour picker redesign stage 5).
 * [id]: stable, saved as the last palette chosen; never rename one. [builtIn]: one of
 * [BuiltInPalettes], not made by the user (user palettes come later and will be false).
 * [toolbar]: the names of the colours, from [colors], that the toolbar's quick swatches show while
 * this palette is chosen (owner, 20 Dec 2026); empty means its first [TOOLBAR_COUNT].
 */
data class ColorPalette(
    val id: String,
    val name: String,
    val description: String? = null,
    val colors: List<NamedColor>,
    val builtIn: Boolean = true,
    val toolbar: List<String> = emptyList(),
) {
    /** The colours on the toolbar, in order: those [toolbar] names, else the first few. */
    val toolbarColors: List<NamedColor>
        get() = if (toolbar.isEmpty()) colors.take(TOOLBAR_COUNT)
        else toolbar.mapNotNull { name -> colors.firstOrNull { it.name == name } }

    companion object {
        const val TOOLBAR_COUNT = 5
    }
}

private fun c(name: String, argb: Long) = NamedColor(name, argb.toInt())

/**
 * The palettes that come with the app. To add one: define it here and put it in [all], in the
 * order the picker shows them. About 12 colours each, in the order they appear in the grid.
 */
object BuiltInPalettes {

    val EVERYDAY = ColorPalette(
        id = "everyday",
        name = "Everyday",
        description = "Standard writing colours",
        toolbar = listOf("Black", "Blue", "Red", "Green", "Purple"),
        colors = listOf(
            FavouriteColors.BLACK, c("Graphite", 0xFF5F6368), c("Brown", 0xFF7B4B2A),
            FavouriteColors.RED, c("Orange", 0xFFD35400), c("Pink", 0xFFC2185B),
            FavouriteColors.PURPLE, c("Navy", 0xFF1B2A6B), FavouriteColors.BLUE,
            c("Sky", 0xFF1A88C9), c("Teal", 0xFF00796B), FavouriteColors.GREEN,
        )
    )

    val PROFESSIONAL = ColorPalette(
        id = "professional",
        name = "Professional",
        description = "Understated colours for meetings and reviews",
        toolbar = listOf("Charcoal", "Navy", "Teal", "Burgundy", "Forest"),
        colors = listOf(
            c("Charcoal", 0xFF2E3440), c("Slate", 0xFF4C566A), c("Grey", 0xFF8A8F98),
            c("Navy", 0xFF1F3A5F), c("Steel blue", 0xFF3B6E8F), c("Teal", 0xFF2F6F6A),
            c("Forest", 0xFF2E5E3E), c("Olive", 0xFF5B6236), c("Taupe", 0xFF6E6259),
            c("Burgundy", 0xFF7A2E3A), c("Brick", 0xFF9C4A3C), c("Plum", 0xFF5D3F6A),
        )
    )

    val PASTEL = ColorPalette(
        id = "pastel",
        name = "Pastel",
        description = "Soft, muted colours",
        toolbar = listOf("Rose", "Butter", "Mint", "Powder blue", "Lavender"),
        colors = listOf(
            c("Rose", 0xFFF4A6B7), c("Peach", 0xFFF8C4A4), c("Butter", 0xFFF6E3A1),
            c("Mint", 0xFFB8E2C8), c("Sage", 0xFFC5D8B0), c("Aqua", 0xFFA8DCE0),
            c("Powder blue", 0xFFAFCBEF), c("Periwinkle", 0xFFC3C6F2), c("Lavender", 0xFFD3BDEB),
            c("Lilac", 0xFFE5C3E3), c("Blush", 0xFFEBC9C3), c("Dove", 0xFFD6D3CF),
        )
    )

    val EARTH_TONES = ColorPalette(
        id = "earth_tones",
        name = "Earth Tones",
        description = "Warm, natural colours",
        toolbar = listOf("Espresso", "Rust", "Terracotta", "Ochre", "Moss"),
        colors = listOf(
            c("Espresso", 0xFF3E2A1E), c("Walnut", 0xFF5C3D2E), c("Rust", 0xFF8B3A1E),
            c("Clay", 0xFFA0522D), c("Terracotta", 0xFFC4663F), c("Ochre", 0xFFC89B3C),
            c("Mustard", 0xFFB08D2A), c("Olive", 0xFF6B6B2F), c("Moss", 0xFF556B2F),
            c("Sage", 0xFF7D8F69), c("Sand", 0xFFC2A878), c("Stone", 0xFF8B8378),
        )
    )

    val VIBRANT = ColorPalette(
        id = "vibrant",
        name = "Vibrant",
        description = "Saturated colours for brainstorming and diagrams",
        toolbar = listOf("Red", "Orange", "Green", "Blue", "Purple"),
        colors = listOf(
            c("Red", 0xFFE53935), c("Orange", 0xFFFB8C00), c("Amber", 0xFFFFB300),
            c("Yellow", 0xFFFDD835), c("Lime", 0xFF7CB342), c("Green", 0xFF43A047),
            c("Teal", 0xFF00897B), c("Cyan", 0xFF00ACC1), c("Blue", 0xFF1E88E5),
            c("Indigo", 0xFF3949AB), c("Purple", 0xFF8E24AA), c("Magenta", 0xFFD81B60),
        )
    )

    val MONOCHROME = ColorPalette(
        id = "monochrome",
        name = "Monochrome",
        description = "Black, white and shades of grey",
        toolbar = listOf("Black", "Charcoal", "Grey 50", "Light grey", "White"),
        colors = listOf(
            c("Black", 0xFF000000), c("Near black", 0xFF1A1A1A), c("Charcoal", 0xFF333333),
            c("Dark grey", 0xFF4D4D4D), c("Grey 60", 0xFF666666), c("Grey 50", 0xFF808080),
            c("Grey 40", 0xFF999999), c("Grey 30", 0xFFB3B3B3), c("Light grey", 0xFFCCCCCC),
            c("Silver", 0xFFE0E0E0), c("Mist", 0xFFF0F0F0), c("White", 0xFFFFFFFF),
        )
    )

    val HIGHLIGHTER = ColorPalette(
        id = "highlighter",
        name = "Highlighter",
        description = "Light colours for highlighting",
        toolbar = listOf("Yellow", "Orange", "Pink", "Green", "Blue"),
        colors = listOf(
            c("Yellow", 0xFFFFEB3B), c("Lemon", 0xFFFFF176), c("Orange", 0xFFFFB74D),
            c("Peach", 0xFFFFCC80), c("Pink", 0xFFF48FB1), c("Rose", 0xFFF8BBD0),
            c("Green", 0xFFA5D6A7), c("Lime", 0xFFC5E1A5), c("Aqua", 0xFF80DEEA),
            c("Blue", 0xFF90CAF9), c("Lavender", 0xFFCE93D8), c("Grey", 0xFFE0E0E0),
        )
    )

    val COLOURED_PENCIL = ColorPalette(
        id = "coloured_pencil",
        name = "Coloured Pencil",
        description = "Muted, natural coloured-pencil tones",
        toolbar = listOf("Graphite", "Vermilion", "Ochre", "Sap green", "Prussian blue"),
        colors = listOf(
            c("Graphite", 0xFF4A4A4A), c("Sepia", 0xFF704B33), c("Burnt orange", 0xFFC26A3A),
            c("Vermilion", 0xFFC2453A), c("Crimson", 0xFF9E2F43), c("Ochre", 0xFFC9A24A),
            c("Sap green", 0xFF6B8E3A), c("Viridian", 0xFF3E7A66), c("Cerulean", 0xFF4A7FA8),
            c("Prussian blue", 0xFF2F4F6F), c("Indigo", 0xFF3F4A7A), c("Violet", 0xFF6E4C8A),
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
     * The name of [color] (opacity aside): from [preferred] first, then the favourites, then any
     * built-in palette; else its hex code.
     */
    fun nameOf(color: Int, preferred: ColorPalette? = null): String =
        (listOfNotNull(preferred?.colors, FavouriteColors.defaults) + all.map { it.colors })
            .firstNotNullOfOrNull { FavouriteColors.matching(color, it) }?.name
            ?: "#%06X".format(color and 0xFFFFFF)
}
