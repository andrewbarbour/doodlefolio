package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.tools.ColorWidths
import com.boox.day.editor.tools.NibUse
import com.boox.day.editor.utils.Pen
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The width of the tool's colour (Dec 2026, colour picker redesign stage 9): a slider, thin on the
 * left and thick on the right, and under it a line drawn the way the tool draws, in its colour, at
 * that width. Sliding changes the line at once; on lifting, [onWidth] gets the width, which the
 * tool keeps for this colour. [width]: the colour's width now; [color]: what a stroke would be
 * saved with (the colour, with the tool's opacity as its alpha).
 */
@Composable
fun WidthControl(
    pen: Pen,
    color: Int,
    width: Float,
    onWidth: (Float) -> Unit,
    modifier: Modifier = Modifier,
    controlWidth: Dp = WIDTH_CONTROL_WIDTH,
    nib: NibUse? = null,
) {
    val range = ColorWidths.range(pen)
    // The width shown while the slider moves; saved when it is let go
    val shownState = remember(pen, color, width) { mutableStateOf(width.coerceIn(range.start, range.endInclusive)) }
    var shown by shownState
    val commit by rememberUpdatedState { onWidth(shown) }
    fun fraction(w: Float) = (w - range.start) / (range.endInclusive - range.start)

    Column(modifier.width(controlWidth)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Width", fontSize = 13.sp, color = LABEL)
            Canvas(
                Modifier
                    .weight(1f)
                    .height(SLIDER_TARGET)
                    .padding(horizontal = 8.dp)
                    .semantics {
                        contentDescription = "Width"
                        stateDescription = "${shown.roundToInt()} pixels"
                        progressBarRangeInfo = ProgressBarRangeInfo(shown, range, steps = 0)
                        setProgress { value -> shown = ColorWidths.snap(pen, value); commit(); true }
                    }
                    .pointerInput(pen, shownState) {  // restarted with each new width, so it moves the shown one
                        val inset = THUMB_RADIUS.toPx()
                        followTouch(onEnd = { commit() }) { x, _ ->
                            val f = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                            shown = ColorWidths.snap(pen, range.start + f * (range.endInclusive - range.start))
                        }
                    }
            ) {
                val inset = THUMB_RADIUS.toPx()
                val cy = size.height / 2
                // A wedge: thin on the left, thick on the right
                val thin = 2.dp.toPx()
                val thick = 12.dp.toPx()
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(inset, cy - thin / 2)
                    lineTo(size.width - inset, cy - thick / 2)
                    lineTo(size.width - inset, cy + thick / 2)
                    lineTo(inset, cy + thin / 2)
                    close()
                }
                drawPath(path, TRACK)
                val x = inset + fraction(shown) * (size.width - 2 * inset)
                drawCircle(Color.Black.copy(alpha = 0.55f), THUMB_RADIUS.toPx() + 1.5.dp.toPx(), Offset(x, cy))
                drawCircle(Color.White, THUMB_RADIUS.toPx(), Offset(x, cy))
                drawCircle(Color(color or (0xFF shl 24)), THUMB_RADIUS.toPx() - 3.dp.toPx(), Offset(x, cy))
            }
            Text("${shown.roundToInt()}", fontSize = 13.sp, color = LABEL, modifier = Modifier.width(26.dp))
        }
        StrokePreview(pen, color, shown, Modifier.fillMaxWidth().height(PREVIEW_HEIGHT), nib)
    }
}

/**
 * A wave across the box, drawn by the page's own stroke drawing ([drawStroke]), so it looks like
 * the tool's ink: the Pencil's grain, the Highlighter's see-through shade. Pixel for pixel, as on
 * the page; a width taller than the box is cut off at its edges.
 */
@Composable
internal fun StrokePreview(pen: Pen, color: Int, width: Float, modifier: Modifier = Modifier, nib: NibUse? = null) {
    val shape = RoundedCornerShape(8.dp)
    Canvas(
        modifier
            .background(Color.White, shape)
            .border(1.dp, BORDER, shape)
            .clipToBounds()
            .semantics { contentDescription = "Preview of the line" }
    ) {
        val margin = (width / 2 + 6.dp.toPx()).coerceAtMost(size.width / 4)
        val amplitude = (size.height / 2 - width / 2 - 4.dp.toPx()).coerceIn(0f, size.height / 5)
        val steps = 40
        val points = (0..steps).map { i ->
            val t = i / steps.toFloat()
            StrokePoint(
                x = margin + t * (size.width - 2 * margin),
                y = size.height / 2 + amplitude * sin(t * 2 * Math.PI).toFloat(),
                pressure = 2600f + 1200f * sin(t * Math.PI).toFloat()
            )
        }
        val stroke = if (nib != null) nibSample(size.width, size.height, width, color, nib, loops = 7) else Stroke(
            size = width, pen = pen, color = color, maxPressure = 4096,
            top = 0f, bottom = size.height, left = 0f, right = size.width,
            points = points, pageId = "preview"
        )
        drawIntoCanvas { canvas ->
            runCatching { drawStroke(canvas.nativeCanvas, stroke, Offset.Zero) }
        }
        drawRoundRect(BORDER, size = Size(size.width, size.height), cornerRadius = CornerRadius(8.dp.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}

/** Fits the swatch row: eight swatches and the wheel. */
val WIDTH_CONTROL_WIDTH: Dp = 324.dp
private val SLIDER_TARGET = 44.dp
private val THUMB_RADIUS = 12.dp
private val PREVIEW_HEIGHT = 64.dp
private val TRACK = Color(0xFF9E9E9E)
private val LABEL = Color(0xFF444444)
private val BORDER = Color(0xFFD0D0D0)
