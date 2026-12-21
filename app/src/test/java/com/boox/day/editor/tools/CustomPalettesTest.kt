package com.boox.day.editor.tools

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.boox.day.data.datastore.CustomPaletteStore
import com.boox.day.editor.utils.Pen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each tool's own palette (Dec 2026, colour picker redesign stage 8). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CustomPalettesTest {

    @Test
    fun aToolsOwnPaletteStartsAsACopyOfThePaletteItWasMadeFrom() {
        val mine = CustomPalettes.create(Pen.MARKER, BuiltInPalettes.VIBRANT)
        assertEquals("custom_marker", mine.id)
        assertEquals("My Marker", mine.name)
        assertFalse(mine.builtIn)
        assertEquals(BuiltInPalettes.VIBRANT.colors, mine.colors)  // the same colours and names
        assertEquals("Your own, made from Vibrant", mine.description)
    }

    @Test
    fun oneColourChangesAndTheRestStay() {
        val mine = CustomPalettes.create(Pen.BALLPEN, BuiltInPalettes.EVERYDAY)
        val edited = CustomPalettes.withColor(Pen.BALLPEN, mine, 2, 0x66123456)
        assertEquals(0xFF123456.toInt(), edited.colors[2].argb)  // opaque: opacity is the tool's
        assertEquals("#123456", edited.colors[2].name)
        assertEquals(mine.colors.filterIndexed { i, _ -> i != 2 }, edited.colors.filterIndexed { i, _ -> i != 2 })
        assertEquals(mine.description, edited.description)
        // Out of range: nothing changes
        assertEquals(mine.colors, CustomPalettes.withColor(Pen.BALLPEN, mine, 8, 0xFF000000.toInt()).colors)
    }

    @Test
    fun theOlderColouredBallpointsShareThePensPalette() {
        assertEquals(CustomPalettes.idFor(Pen.BALLPEN), CustomPalettes.idFor(Pen.REDBALLPEN))
        assertEquals("My Pen", CustomPalettes.nameFor(Pen.BLUEBALLPEN))
        assertEquals("custom_fountain", CustomPalettes.idFor(Pen.FOUNTAIN))
    }

    @Test
    fun savedTextRoundTripsAndDamagedTextIsIgnored() {
        val mine = CustomPalettes.withColor(Pen.PENCIL, CustomPalettes.create(Pen.PENCIL, BuiltInPalettes.MONOCHROME), 0, 0xFFB5179E.toInt())
        assertEquals(mine, CustomPalettes.decode(Pen.PENCIL, CustomPalettes.encode(mine)))
        for (bad in listOf(null, "", "Everyday", "Everyday;#000000", "Everyday;#000000,#ZZZZZZ,#000000,#000000,#000000,#000000,#000000,#000000")) {
            assertNull(bad, CustomPalettes.decode(Pen.PENCIL, bad))
        }
    }

    @Test
    fun eachToolKeepsItsOwnPaletteOnThisTablet() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertNull(CustomPaletteStore.load(context, Pen.BRUSH))
        val brush = CustomPalettes.create(Pen.BRUSH, BuiltInPalettes.EARTH_TONES)
        val pen = CustomPalettes.create(Pen.BALLPEN, BuiltInPalettes.PASTEL)
        CustomPaletteStore.save(context, Pen.BRUSH, brush)
        CustomPaletteStore.save(context, Pen.BALLPEN, pen)
        assertEquals(brush, CustomPaletteStore.load(context, Pen.BRUSH))
        assertEquals(pen, CustomPaletteStore.load(context, Pen.GREENBALLPEN))
        CustomPaletteStore.delete(context, Pen.BRUSH)
        assertNull(CustomPaletteStore.load(context, Pen.BRUSH))
        assertEquals(pen, CustomPaletteStore.load(context, Pen.BALLPEN))
    }

    @Test
    fun theToolsOwnPaletteIsListedFirstAndFallsBackWhenGone() {
        val mine = CustomPalettes.create(Pen.HIGHLIGHTER, BuiltInPalettes.HIGHLIGHTER)
        val list = ToolPalettes.listFor(Pen.HIGHLIGHTER, mine)
        assertEquals(mine, list.first())
        assertEquals(BuiltInPalettes.all.size + 1, list.size)
        assertEquals(ToolPalettes.orderedFor(Pen.HIGHLIGHTER), ToolPalettes.listFor(Pen.HIGHLIGHTER, null))
        assertEquals(mine, ToolPalettes.resolve(Pen.HIGHLIGHTER, mine.id, mine))
        // Deleted, or another tool's: the tool's default
        assertEquals(BuiltInPalettes.HIGHLIGHTER, ToolPalettes.resolve(Pen.HIGHLIGHTER, mine.id, null))
        assertEquals(BuiltInPalettes.VIBRANT, ToolPalettes.resolve(Pen.MARKER, "custom_pencil", null))
        assertEquals(BuiltInPalettes.PASTEL, ToolPalettes.resolve(Pen.MARKER, "pastel", null))
    }
}
