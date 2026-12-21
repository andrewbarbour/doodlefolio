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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import com.boox.day.editor.tools.NamedColor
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
 * The favourite colour swatches draw as round, ringed and outlined as they should (Dec 2026, colour
 * picker redesign stage 3). Pictures, at 3× for a closer look, go to build/color-swatch-previews/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w1100dp-h600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorSwatchRenderTest {

    @Test
    fun theRowIsAPalettesEightColoursAndTheWheelInOneLine() {
        val (bounds, _) = render("favourites-blue") {
            ColorSwatchRow(currentColor = FavouriteColors.BLUE.argb, onPick = {}, onMoreColors = {}, favourites = com.boox.day.editor.tools.BuiltInPalettes.EVERYDAY.colors, modifier = it)
        }
        assertEquals(324f, bounds.width / SCALE)
        assertEquals(36f, bounds.height / SCALE)
    }

    @Test
    fun aColourThatIsNoFavouriteShowsInTheWheel() {
        val (_, image) = render("custom-yellow") {
            ColorSwatchRow(currentColor = 0xFFFFEB3B.toInt(), onPick = {}, onMoreColors = {}, modifier = it)
        }
        // The wheel is the sixth target: its centre carries the tool's yellow
        val centre = image.getPixel(((5 * 36 + 18) * SCALE).toInt(), (18 * SCALE).toInt())
        assertEquals(0xFFFFEB3B.toInt(), centre)
    }

    @Test
    fun whiteAndLightSwatchesHaveAnOutline() {
        val light = listOf(NamedColor("White", 0xFFFFFFFF.toInt()), NamedColor("Yellow", 0xFFFFEB3B.toInt()))
        val (_, image) = render("light-colours") {
            ColorSwatchRow(currentColor = 0xFF000000.toInt(), onPick = {}, onMoreColors = {}, favourites = light, modifier = it)
        }
        // The white swatch's edge, 12 dp out from its centre, is grey, not white
        val y = (18 * SCALE).toInt()
        val edge = (((18 - 12) * SCALE).toInt() - 2..((18 - 12) * SCALE).toInt() + 2).map { image.getPixel(it, y) }
        assertTrue(edge.joinToString { Integer.toHexString(it) }, edge.any { it != 0xFFFFFFFF.toInt() })
    }

    @Test
    fun theRowShowsAllTheChosenPalettesColours() {
        val earth = com.boox.day.editor.tools.BuiltInPalettes.EARTH_TONES
        val terracotta = earth.colors[2].argb
        val (bounds, image) = render("earth-tones-terracotta") {
            ColorSwatchRow(currentColor = terracotta, onPick = {}, onMoreColors = {}, favourites = earth.colors, modifier = it)
        }
        assertEquals(324f, bounds.width / SCALE)
        // The third swatch is terracotta, ringed: its centre has that colour
        assertEquals(terracotta, image.getPixel(((2 * 36 + 18) * SCALE).toInt(), (18 * SCALE).toInt()))
    }

    @Test
    fun theFoldedButtonIsOneToolbarButton() {
        val (bounds, _) = render("button") {
            ColorSwatchButton(currentColor = FavouriteColors.RED.argb, onPick = {}, onMoreColors = {}, onOpenChange = {}, modifier = it)
        }
        assertEquals(44f, bounds.width / SCALE)
    }

    /** Draws [content] on white at [SCALE]× and returns its bounds in pixels and the picture. */
    private fun render(name: String, content: @Composable (Modifier) -> Unit): Pair<Rect, Bitmap> {
        var bounds = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(SCALE, 1f)) {
                    Box(Modifier.size(340.dp, 50.dp).background(Color.White)) {
                        Column(Modifier.padding(0.dp)) {
                            content(Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf((340 * SCALE).toInt(), image.width), minOf((50 * SCALE).toInt(), image.height))
            val out = File("build/color-swatch-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return bounds to image
        } finally {
            runCatching { controller.pause().stop().destroy() }
        }
    }

    private companion object { const val SCALE = 3f }
}
