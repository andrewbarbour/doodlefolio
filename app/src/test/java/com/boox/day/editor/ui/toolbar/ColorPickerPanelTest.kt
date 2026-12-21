package com.boox.day.editor.ui.toolbar

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.boox.day.editor.tools.FavouriteColors
import com.boox.day.editor.tools.WritingPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The colour picker panel (Dec 2026, colour picker redesign stage 4): its palette, where it goes on
 * the screen, and how it draws. Pictures go to build/color-picker-previews/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorPickerPanelTest {

    @Test
    fun thePaletteIsTwelveDistinctWritingColoursWithTheFavourites() {
        val palette = WritingPalette.colors
        assertEquals(12, palette.size)
        assertEquals(12, palette.map { it.argb and 0xFFFFFF }.toSet().size)
        assertTrue(palette.containsAll(FavouriteColors.defaults))
        // Dark enough to write with on white: none needs the light outline
        for (color in palette) assertTrue(color.name, !FavouriteColors.isLight(color.argb))
    }

    @Test
    fun aColourIsNamedOrShownAsHex() {
        assertEquals("Blue", WritingPalette.nameOf(FavouriteColors.BLUE.argb))
        assertEquals("Teal", WritingPalette.nameOf(0xFF00796B.toInt()))
        assertEquals("#FFEB3B", WritingPalette.nameOf(0xFFFFEB3B.toInt()))
    }

    private val window = IntSize(800, 1280)
    private val panel = IntSize(308, 440)

    @Test
    fun thePanelOpensUnderItsAnchorCentredOnIt() {
        val anchor = IntRect(400, 300, 440, 344)
        assertEquals(IntOffset(420 - 154, 350), placePanel(anchor, window, panel, margin = 8, gap = 6))
    }

    @Test
    fun thePanelStaysInsideTheLeftAndRightEdges() {
        assertEquals(8, placePanel(IntRect(0, 300, 44, 344), window, panel, 8, 6).x)
        assertEquals(800 - 308 - 8, placePanel(IntRect(760, 300, 800, 344), window, panel, 8, 6).x)
    }

    @Test
    fun thePanelGoesAboveAnAnchorNearTheBottom() {
        val anchor = IntRect(400, 1200, 440, 1244)
        assertEquals(1200 - 6 - 440, placePanel(anchor, window, panel, 8, 6).y)
    }

    @Test
    fun aPanelTallerThanTheRoomEitherSideStaysOnScreen() {
        // Landscape phone: 400 px tall, anchor in the middle
        val y = placePanel(IntRect(400, 180, 440, 224), IntSize(800, 400), IntSize(308, 380), 8, 6).y
        assertTrue("$y", y >= 8 && y + 380 <= 400)
    }

    @Test
    fun thePanelIsCompactAndDraws() {
        val panelBounds = render("picker-blue", FavouriteColors.BLUE.argb)
        assertEquals(308f, panelBounds.width)
        // Small enough to leave most of the page in view: under a third of a portrait tablet's height
        assertTrue("${panelBounds.height}", panelBounds.height <= 1280 / 3f + 40)
        render("picker-custom-yellow", 0xFFFFEB3B.toInt())
    }

    private fun render(name: String, color: Int): Rect {
        var bounds = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(Modifier.size(340.dp, 560.dp).background(Color(0xFFEEEEEE))) {
                        ColorPickerPanel(
                            currentColor = color, toolName = "Pen", onPick = {}, onPenWidth = {}, onClose = {},
                            modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf(340, image.width), minOf(560, image.height))
            val out = File("build/color-picker-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            runCatching { controller.pause().stop().destroy() }
        }
        return bounds
    }
}
