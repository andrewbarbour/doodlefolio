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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.boox.day.editor.tools.ToolDefaults
import com.boox.day.editor.utils.Pen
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
 * The tool tray fits and draws on a tablet in both orientations and on a phone-sized screen
 * (Dec 2026, colour picker redesign stage 2). Pictures go to build/tool-tray-previews/.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w1280dp-h1280dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingToolTrayRenderTest {

    private val colors = mapOf(
        Pen.BALLPEN to android.graphics.Color.BLUE,
        Pen.HIGHLIGHTER to 0xFFFFEB3B.toInt(),
    )

    private fun colorOf(pen: Pen) = colors[pen] ?: ToolDefaults.settings.getValue(pen.penName).color

    @Test
    fun trayFitsTabletPortraitLandscapeAndPhone() {
        // TCL NXTPAPER 11-ish portrait and landscape widths, and a 440 dp phone (Palma)
        for ((name, widthDp) in listOf("tablet-portrait" to 800, "tablet-landscape" to 1280, "phone" to 440)) {
            val tray = render(name, widthDp, Pen.BALLPEN)
            assertTrue("$name: ${tray.width} dp wide on $widthDp dp", tray.width <= widthDp - 16)
            // Big enough for a pen: every slot at least 60 dp wide, the tray at least 150 dp tall
            assertTrue("$name: ${tray.width}", tray.width >= 6 * 60)
            assertTrue("$name: ${tray.height}", tray.height >= 150)
        }
    }

    @Test
    fun anOlderColouredBallpointShowsAsThePen() {
        val tray = render("red-ballpoint", 800, Pen.REDBALLPEN)
        assertTrue(tray.width > 0)
    }

    @Test
    fun everyIllustrationBuilds() {
        for (shape in com.boox.day.editor.tools.ToolShape.entries) {
            val picture = ToolIllustrations.build(shape, Color.Blue)
            assertEquals(20f, picture.viewportWidth)
            assertEquals(80f, picture.viewportHeight)
        }
    }

    /** Draws the tray on a [widthDp]-wide white screen at density 1 and returns its size in dp. */
    private fun render(name: String, widthDp: Int, selected: Pen): Rect {
        var tray = Rect.Zero
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var image: Bitmap? = null
        try {
            val activity = controller.get()
            activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Box(
                        Modifier.size(widthDp.dp, 260.dp).background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        DrawingToolTray(
                            selected = selected,
                            colorOf = ::colorOf,
                            onPick = {},
                            slotWidth = ((widthDp - 40) / 6).coerceIn(60, 84).dp,
                            modifier = Modifier.onGloballyPositioned { tray = it.boundsInRoot() }
                        )
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val root = activity.findViewById<View>(android.R.id.content)
            image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            val crop = Bitmap.createBitmap(image, 0, 0, minOf(widthDp, image.width), minOf(260, image.height))
            val out = File("build/tool-tray-previews").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            image?.recycle()
            runCatching { controller.pause().stop().destroy() }
        }
        return tray
    }
}
