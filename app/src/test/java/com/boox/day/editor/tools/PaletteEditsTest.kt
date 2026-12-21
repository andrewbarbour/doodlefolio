package com.boox.day.editor.tools

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.boox.day.data.datastore.CustomPaletteStore
import com.boox.day.editor.utils.Pen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Each tool's edits of the palettes (Dec 2026, colour picker redesign stage 8; owner, 21 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PaletteEditsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun anEditedPaletteKeepsItsIdAndNameAndChangesOneColour() {
        val edited = PaletteEdits.withColor(BuiltInPalettes.HIGHLIGHTER, 1, 0x66123456)
        assertEquals("highlighter", edited.id)
        assertEquals("Highlighter", edited.name)
        assertTrue(edited.edited)
        assertEquals(0xFF123456.toInt(), edited.colors[1].argb)  // opaque: opacity is the tool's
        assertEquals("#123456", edited.colors[1].name)
        val others = { p: ColorPalette -> p.colors.filterIndexed { i, _ -> i != 1 } }
        assertEquals(others(BuiltInPalettes.HIGHLIGHTER), others(edited))
        // Out of range: nothing changes
        assertSame(BuiltInPalettes.HIGHLIGHTER, PaletteEdits.withColor(BuiltInPalettes.HIGHLIGHTER, 8, 0xFF000000.toInt()))
    }

    @Test
    fun aColourChangedBackIsNoEdit() {
        val edited = PaletteEdits.withColor(BuiltInPalettes.EVERYDAY, 0, 0xFFB5179E.toInt())
        val back = PaletteEdits.withColor(edited, 0, InkColors.BLACK.argb)
        assertSame(BuiltInPalettes.EVERYDAY, back)
        assertFalse(back.edited)
    }

    @Test
    fun savedTextRoundTripsAndDamagedTextIsIgnored() {
        val edited = PaletteEdits.withColor(BuiltInPalettes.MONOCHROME, 0, 0xFFB5179E.toInt())
        assertEquals(edited, PaletteEdits.decode(BuiltInPalettes.MONOCHROME, PaletteEdits.encode(edited)))
        for (bad in listOf(null, "", "#000000", "#000000,#ZZZZZZ,#000000,#000000,#000000,#000000,#000000,#000000")) {
            assertNull(bad, PaletteEdits.decode(BuiltInPalettes.MONOCHROME, bad))
        }
    }

    @Test
    fun eachToolKeepsItsOwnEditsOfEachPalette() {
        val penEveryday = PaletteEdits.withColor(BuiltInPalettes.EVERYDAY, 2, 0xFF111111.toInt())
        val penPastel = PaletteEdits.withColor(BuiltInPalettes.PASTEL, 0, 0xFF222222.toInt())
        val fountainEveryday = PaletteEdits.withColor(BuiltInPalettes.EVERYDAY, 5, 0xFF333333.toInt())
        CustomPaletteStore.save(context, Pen.BALLPEN, penEveryday)
        CustomPaletteStore.save(context, Pen.BALLPEN, penPastel)
        CustomPaletteStore.save(context, Pen.FOUNTAIN, fountainEveryday)
        assertEquals(mapOf("everyday" to penEveryday, "pastel" to penPastel), CustomPaletteStore.editsFor(context, Pen.BALLPEN))
        assertEquals(mapOf("everyday" to fountainEveryday), CustomPaletteStore.editsFor(context, Pen.FOUNTAIN))
        // The older coloured ballpoints are the Pen
        assertEquals(penEveryday, CustomPaletteStore.editsFor(context, Pen.REDBALLPEN)["everyday"])
        // Reset: that palette only
        CustomPaletteStore.reset(context, Pen.BALLPEN, "everyday")
        assertEquals(mapOf("pastel" to penPastel), CustomPaletteStore.editsFor(context, Pen.BALLPEN))
        // Saving the original colours removes the edit
        CustomPaletteStore.save(context, Pen.BALLPEN, BuiltInPalettes.PASTEL)
        assertTrue(CustomPaletteStore.editsFor(context, Pen.BALLPEN).isEmpty())
    }

    @Test
    fun theToolSeesItsEditedPalettesInItsOrder() {
        val edited = PaletteEdits.withColor(BuiltInPalettes.PASTEL, 0, 0xFF222222.toInt())
        val list = ToolPalettes.listFor(Pen.HIGHLIGHTER, mapOf("pastel" to edited))
        assertEquals(ToolPalettes.orderedFor(Pen.HIGHLIGHTER).map { it.id }, list.map { it.id })
        assertEquals(edited, list[1])  // Pastel is the Highlighter's second
        assertEquals(edited, ToolPalettes.resolve(Pen.HIGHLIGHTER, "pastel", mapOf("pastel" to edited)))
        assertEquals(BuiltInPalettes.HIGHLIGHTER, ToolPalettes.resolve(Pen.HIGHLIGHTER, "custom_highlighter", emptyMap()))
    }

    @Test
    fun aMyPaletteFromTestBuild45BecomesEditsOfItsPalette() {
        val old = context.getSharedPreferences("custom_palettes", Context.MODE_PRIVATE)
        val colours = BuiltInPalettes.PROFESSIONAL.colors.map { HexColor.format(it.argb) }.toMutableList()
        colours[1] = "#E0115F"
        old.edit().putString("custom_ballpen", "Professional;" + colours.joinToString(",")).commit()
        assertEquals("professional", CustomPaletteStore.carryOverOwnPalette(context, Pen.BALLPEN))
        val carried = CustomPaletteStore.editsFor(context, Pen.BALLPEN).getValue("professional")
        assertEquals(0xFFE0115F.toInt(), carried.colors[1].argb)
        assertFalse(old.contains("custom_ballpen"))
        assertNull(CustomPaletteStore.carryOverOwnPalette(context, Pen.BALLPEN))  // once only
    }
}
