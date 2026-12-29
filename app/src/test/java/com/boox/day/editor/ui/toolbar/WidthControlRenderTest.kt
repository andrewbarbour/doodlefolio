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
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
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
 * The width slider and preview (Dec 2026, colour picker redesign stage 9), drawn at 1 px per dp.
 * PNGs go to build/width-previews.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w800dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidthControlRenderTest {

    @Test
    fun theControlFitsUnderTheSwatchRowForEveryTool() {
        val cases = listOf(
            Triple(Pen.BALLPEN, InkColors.RED.argb, 3f), Triple(Pen.BALLPEN, InkColors.BLUE.argb, 30f),
            Triple(Pen.PENCIL, 0xFF333333.toInt(), 8f), Triple(Pen.FOUNTAIN, InkColors.BLACK.argb, 12f),
            Triple(Pen.MARKER, 0xFF43A047.toInt(), 60f), Triple(Pen.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 40f),
        )
        for ((pen, color, width) in cases) {
            val bounds = render("width-${pen.name.lowercase()}-${width.toInt()}") { modifier ->
                WidthControl(pen, color, width, onWidth = {}, modifier = modifier)
            }
            assertEquals(WIDTH_CONTROL_WIDTH.value, bounds.width)
            assertEquals(108f, bounds.height)  // the 44 dp slider and the 64 dp preview
        }
    }

    @Test
    fun theFountainPenHasItsNibsVariationAndOpacityAsWell() {
        for (nib in listOf("MEDIUM", "STUB")) {
            val setting = PenSetting(6f, InkColors.BLUE.argb, nib = nib)
            val bounds = render("fountain-${nib.lowercase()}") { modifier ->
                Box(modifier) { LineControl(Pen.FOUNTAIN, setting, WIDTH_CONTROL_WIDTH) {} }
            }
            assertEquals(WIDTH_CONTROL_WIDTH.value, bounds.width)
            assertEquals(256f, bounds.height)  // 56 nibs, 108 width, 2 x 40 sliders, 3 gaps of 4
        }
        val ball = render("ballpoint-line") { modifier ->
            Box(modifier) { LineControl(Pen.BALLPEN, PenSetting(6f, InkColors.BLUE.argb), WIDTH_CONTROL_WIDTH) {} }
        }
        assertEquals("other pens keep the width alone", 108f, ball.height)
    }

    @Test
    fun thePickerWithTheWidthControlStaysCompact() {
        val bounds = render("picker-with-width") { modifier ->
            ColorPickerPanel(
                currentColor = InkColors.BLUE.argb, toolName = "Pen", palette = BuiltInPalettes.EVERYDAY,
                onPaletteChange = {}, onPick = {}, onPenWidth = {}, onClose = {}, modifier = modifier,
                edits = PaletteEditActions(onEditColor = { _, _, _ -> }, onReset = {}),
                widthControl = { WidthControl(Pen.BALLPEN, InkColors.BLUE.argb, 5f, onWidth = {}, controlWidth = PANEL_WIDTH - 20.dp) },
            )
        }
        assertTrue("${bounds.height}", bounds.height <= 520)
    }

    private fun render(name: String, content: @Composable (Modifier) -> Unit): Rect {
        var bounds = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(Modifier.size(340.dp, 620.dp).background(Color(0xFFEEEEEE))) {
                        content(Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf(340, image.width), minOf(620, image.height))
            val out = File("build/width-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            runCatching { controller.pause().stop().destroy() }
        }
        return bounds
    }
}
