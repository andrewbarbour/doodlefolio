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
import androidx.compose.ui.unit.dp
import com.boox.day.editor.tools.FavouriteColors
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
 * The custom colour editor (Dec 2026, colour picker redesign stage 7), drawn at 1 px per dp. PNGs
 * go to build/color-editor-previews.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomColorEditorTest {

    @Test
    fun itOpensOnTheToolsColourAndFitsThePickersWidth() {
        val blue = FavouriteColors.BLUE.argb
        val (bounds, image) = render("editor-blue", blue)
        assertEquals(PANEL_WIDTH.value, bounds.width)
        assertTrue("height ${bounds.height}", bounds.height <= 420f)
        // Current and new both show the tool's blue
        assertEquals(blue, image.getPixel(CURRENT_X, PREVIEW_Y))
        assertEquals(blue, image.getPixel(NEW_X, PREVIEW_Y))
        // Apply is on: dark
        assertEquals(0xFF202124.toInt(), image.getPixel(APPLY_X, APPLY_Y))
    }

    @Test
    fun anInvalidHexCodeTurnsApplyOff() {
        val (_, image) = render("editor-invalid", FavouriteColors.RED.argb, text = "#12")
        assertEquals(0xFFB0B0B0.toInt(), image.getPixel(APPLY_X, APPLY_Y))
        // The new colour stays the last valid one
        assertEquals(FavouriteColors.RED.argb, image.getPixel(NEW_X, PREVIEW_Y))
    }

    @Test
    fun aTypedColourMovesTheAreaAndTheSlider() {
        // Typed green: the area takes green's hue, so its bright, saturated side is green (away from the handle)
        val (bounds, image) = render("editor-typed-green", FavouriteColors.BLUE.argb, text = "#00FF00")
        assertEquals(0xFF00FF00.toInt(), image.getPixel(NEW_X, PREVIEW_Y))
        val corner = image.getPixel((bounds.right - 14 - 60).toInt(), AREA_TOP + 20)
        val (r, g, b) = Triple(corner shr 16 and 0xFF, corner shr 8 and 0xFF, corner and 0xFF)
        assertTrue(Integer.toHexString(corner), g > r + 0x60 && g > b + 0x60)
    }

    @Test
    fun touchesMapToColourAndHue() {
        assertEquals(0f to 1f, saturationValueAt(0f, 0f, 200f, 100f))
        assertEquals(1f to 0f, saturationValueAt(200f, 100f, 200f, 100f))
        assertEquals(0.5f to 0.75f, saturationValueAt(100f, 25f, 200f, 100f))
        // Past the edges a stylus still gets the edge, not a jump
        assertEquals(1f to 1f, saturationValueAt(260f, -30f, 200f, 100f))
        assertEquals(0f, hueAt(10f, 300f, 22f))
        assertEquals(360f, hueAt(290f, 300f, 22f))
        assertEquals(180f, hueAt(150f, 300f, 22f))
    }

    private fun render(name: String, color: Int, text: String? = null): Pair<Rect, Bitmap> {
        var bounds = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(Modifier.size(340.dp, 500.dp).background(Color(0xFFEEEEEE))) {
                        CustomColorEditor(
                            initialColor = color, toolName = "Pen", onApply = {}, onCancel = {}, initialText = text,
                            modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf(340, image.width), minOf(500, image.height))
            val out = File("build/color-editor-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return bounds to image
        } finally {
            runCatching { controller.pause().stop().destroy() }
        }
    }

    private companion object {
        // Padding 6 + header 48 + gap 8 puts the previews at 62..106; each half is 60 wide from x 14
        const val PREVIEW_Y = 84
        const val CURRENT_X = 40
        const val NEW_X = 100
        // Apply: the right end of the header, inside its pill's padding
        const val APPLY_X = 308 - 14 - 6
        const val APPLY_Y = 30
        // Below the previews (44), their labels and the gap
        const val AREA_TOP = 140
    }
}
