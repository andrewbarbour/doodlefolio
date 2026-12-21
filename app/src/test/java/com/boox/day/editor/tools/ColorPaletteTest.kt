package com.boox.day.editor.tools

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.boox.day.data.datastore.ColorPreferencesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The built-in colour palettes and the palette last chosen (Dec 2026, colour picker redesign stage 5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ColorPaletteTest {

    @Test
    fun theEightBuiltInPalettesInOrder() {
        assertEquals(
            listOf("Everyday", "Professional", "Pastel", "Earth Tones", "Vibrant", "Monochrome", "Highlighter", "Coloured Pencil"),
            BuiltInPalettes.all.map { it.name }
        )
    }

    @Test
    fun eachHasAnIdADescriptionAboutTwelveDistinctColoursAndIsBuiltIn() {
        assertEquals(BuiltInPalettes.all.size, BuiltInPalettes.all.map { it.id }.toSet().size)
        for (palette in BuiltInPalettes.all) {
            assertTrue(palette.id, palette.builtIn)
            assertTrue(palette.id, palette.id.matches(Regex("[a-z_]+")))
            assertFalse(palette.id, palette.description.isNullOrBlank())
            assertTrue("${palette.id}: ${palette.colors.size}", palette.colors.size in 10..14)
            assertEquals(palette.id, palette.colors.size, palette.colors.map { it.argb and 0xFFFFFF }.toSet().size)
            assertTrue(palette.id, palette.colors.all { (it.argb ushr 24) == 0xFF })  // opaque: opacity is the tool's
        }
    }

    @Test
    fun theColoursSuitWhatEachPaletteIsFor() {
        // Writing palettes read well on white; highlighter colours are light enough to write through
        for (palette in listOf(BuiltInPalettes.EVERYDAY, BuiltInPalettes.PROFESSIONAL)) {
            for (color in palette.colors) assertFalse("${palette.name} ${color.name}", FavouriteColors.isLight(color.argb))
        }
        for (color in BuiltInPalettes.HIGHLIGHTER.colors) assertTrue(color.name, FavouriteColors.isLight(color.argb))
        assertTrue(BuiltInPalettes.EVERYDAY.colors.containsAll(FavouriteColors.defaults))
        val greys = BuiltInPalettes.MONOCHROME.colors.map { it.argb }
        assertTrue(greys.all { ((it shr 16) and 0xFF) - (it and 0xFF) in -3..3 })  // no hue
        assertTrue(0xFFFFFFFF.toInt() in greys && 0xFF000000.toInt() in greys)
    }

    @Test
    fun eachPaletteNamesFiveOfItsOwnColoursForTheToolbar() {
        for (palette in BuiltInPalettes.all) {
            assertEquals(palette.id, palette.toolbar, palette.toolbarColors.map { it.name })  // every name found
            assertEquals(palette.id, ColorPalette.TOOLBAR_COUNT, palette.toolbarColors.toSet().size)
        }
        // Everyday's are the favourites, so the toolbar is as before until another palette is chosen
        assertEquals(FavouriteColors.defaults, BuiltInPalettes.EVERYDAY.toolbarColors)
        // A palette that names none shows its first five
        val plain = ColorPalette("plain", "Plain", colors = BuiltInPalettes.VIBRANT.colors)
        assertEquals(BuiltInPalettes.VIBRANT.colors.take(5), plain.toolbarColors)
    }

    @Test
    fun anUnknownIdGivesEveryday() {
        for (palette in BuiltInPalettes.all) assertEquals(palette, BuiltInPalettes.byId(palette.id))
        assertEquals(BuiltInPalettes.EVERYDAY, BuiltInPalettes.byId("from_a_newer_version"))
        assertEquals(BuiltInPalettes.EVERYDAY, BuiltInPalettes.byId(null))
    }

    @Test
    fun theLastPaletteChosenIsKept() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(BuiltInPalettes.EVERYDAY, ColorPreferencesStore.palette(context))
        ColorPreferencesStore.setPalette(context, BuiltInPalettes.PASTEL)
        assertEquals(BuiltInPalettes.PASTEL, ColorPreferencesStore.palette(context))
        ColorPreferencesStore.setPalette(context, BuiltInPalettes.COLOURED_PENCIL)
        assertEquals(BuiltInPalettes.COLOURED_PENCIL, ColorPreferencesStore.palette(context))
    }

    @Test
    fun aColourIsNamedFromTheChosenPaletteFirst() {
        assertEquals("Blue", BuiltInPalettes.nameOf(FavouriteColors.BLUE.argb))
        assertEquals("Teal", BuiltInPalettes.nameOf(0xFF00796B.toInt()))
        assertEquals("Yellow", BuiltInPalettes.nameOf(0xFFFFEB3B.toInt()))
        assertEquals("Sage", BuiltInPalettes.nameOf(0xFF7D8F69.toInt(), BuiltInPalettes.EARTH_TONES))
        assertEquals("#123456", BuiltInPalettes.nameOf(0xFF123456.toInt()))
    }
}
