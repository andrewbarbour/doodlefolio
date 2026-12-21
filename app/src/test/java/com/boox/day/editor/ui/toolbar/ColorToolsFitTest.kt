package com.boox.day.editor.ui.toolbar

import android.app.Application
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where the favourite colours go on the bar (Dec 2026, colour picker redesign stage 3): the row where
 * it fits, else one colour button, without pushing the other tools off. Off BOOX, so no Boox Notes button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ColorToolsFitTest {

    @Test
    fun aTabletInLandscapeShowsTheRowAndKeepsEveryTool() {
        for (memos in listOf(true, false)) {
            val colors = regularColorTools(1280.dp, hasPageNav = true, booxNotes = false)
            assertEquals(ColorTools.SWATCH_ROW, colors)
            assertEquals(
                emptySet<BarTool>(),
                regularToolbarOverflow(1280.dp, isMemos = memos, hasPageNav = true, colorTools = colors, booxNotes = false)
            )
        }
    }

    @Test
    fun aTabletInPortraitShowsTheButtonAndKeepsEveryTool() {
        // 800 dp: the row would push lasso, AI, Insert and Meeting notes into ≡; the button pushes none
        for (memos in listOf(true, false)) {
            val colors = regularColorTools(800.dp, hasPageNav = true, booxNotes = false)
            assertEquals(ColorTools.SWATCH_BUTTON, colors)
            assertEquals(
                emptySet<BarTool>(),
                regularToolbarOverflow(800.dp, isMemos = memos, hasPageNav = true, colorTools = colors, booxNotes = false)
            )
        }
    }

    @Test
    fun theRowIsCompactAndEachSwatchIsAStylusTarget() {
        assertEquals(324.dp, ColorTools.SWATCH_ROW.width)  // a palette's eight colours and the wheel, 36 dp each
        assertEquals(44.dp, ColorTools.SWATCH_BUTTON.width)
    }

    @Test
    fun aNarrowBarFoldsTheColoursIntoOneButtonOrIntoTheMenu() {
        val fit = compactToolbarFit(560.dp, hasPageNav = false, hasPenSettings = true, swatches = true)
        assertEquals(ColorTools.SWATCH_BUTTON, fit.colors)
        assertFalse(fit.penSettings)  // pen size & colour is in ≡ then
        // A phone-sized bar with page navigation has no room even for the button: the colours are in ≡
        assertNull(compactToolbarFit(440.dp, hasPageNav = true, hasPenSettings = true, swatches = true).colors)
    }

    @Test
    fun booxTabletsKeepThePenSizeIndicator() {
        assertNull(compactToolbarFit(560.dp, hasPageNav = false, hasPenSettings = true, swatches = false).colors)
        // The regular bar's old widths are unchanged there: RegularToolbarOverflowTest
    }
}
