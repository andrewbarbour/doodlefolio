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
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.ColorPalette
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

    private val window = IntSize(800, 1280)
    private val panel = IntSize(308, 480)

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
        assertEquals(1200 - 6 - 480, placePanel(anchor, window, panel, 8, 6).y)
    }

    @Test
    fun aPanelTallerThanTheRoomEitherSideStaysOnScreen() {
        // Landscape phone: 400 px tall, anchor in the middle
        val y = placePanel(IntRect(400, 180, 440, 224), IntSize(800, 400), IntSize(308, 380), 8, 6).y
        assertTrue("$y", y >= 8 && y + 380 <= 400)
    }

    @Test
    fun thePanelIsCompactAndDraws() {
        val panelBounds = render("picker-blue", InkColors.BLUE.argb)
        assertEquals(308f, panelBounds.width)
        // Small enough to leave most of the page in view: under 500 dp, two fifths of a portrait tablet
        assertTrue("${panelBounds.height}", panelBounds.height <= 500)
        render("picker-highlighter-yellow", 0xFFFFEB3B.toInt(), BuiltInPalettes.HIGHLIGHTER)
        for (palette in listOf(BuiltInPalettes.PASTEL, BuiltInPalettes.MONOCHROME, BuiltInPalettes.COLOURED_PENCIL)) {
            render("picker-${palette.id}", InkColors.BLUE.argb, palette)
        }
    }

    @Test
    fun theToolsOwnPaletteCanBeMadeEditedAndStaysCompact() {
        val own = OwnPaletteActions("My Pen", exists = true, onMake = {}, onEditColor = { _, _ -> }, onDelete = {})
        val mine = com.boox.day.editor.tools.CustomPalettes.create(com.boox.day.editor.utils.Pen.BALLPEN, BuiltInPalettes.EVERYDAY)
        render("picker-make-own", InkColors.BLUE.argb, BuiltInPalettes.PASTEL, own)
        render("picker-own", InkColors.BLUE.argb, mine, own)
        val editing = render("picker-own-editing", InkColors.BLUE.argb, mine, own, editing = true)
        assertTrue("${editing.height}", editing.height <= 500)
    }

    private fun render(
        name: String, color: Int, palette: ColorPalette = BuiltInPalettes.EVERYDAY,
        own: OwnPaletteActions? = null, editing: Boolean = false,
    ): Rect {
        var bounds = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(Modifier.size(340.dp, 620.dp).background(Color(0xFFEEEEEE))) {
                        ColorPickerPanel(
                            currentColor = color, toolName = "Pen", palette = palette, onPaletteChange = {},
                            onPick = {}, onPenWidth = {}, onClose = {}, own = own, editingOwn = editing,
                            modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf(340, image.width), minOf(620, image.height))
            val out = File("build/color-picker-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            runCatching { controller.pause().stop().destroy() }
        }
        return bounds
    }
}
