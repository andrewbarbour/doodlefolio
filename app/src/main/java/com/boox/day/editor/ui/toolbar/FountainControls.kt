package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.tools.FountainNib
import com.boox.day.editor.tools.NibUse
import com.boox.day.editor.tools.ToolDefaults
import com.boox.day.editor.tools.nibFor
import com.boox.day.editor.tools.strokeColor
import com.boox.day.editor.tools.withWidth
import com.boox.day.editor.tools.writtenWith
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import com.boox.day.ui.noRippleClickable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What can be set for the line [pen] draws, under its colours: the width with a preview. The
 * Fountain pen also has its nib, how much the line varies and the ink's opacity (Dec 2026).
 */
@Composable
fun LineControl(pen: Pen, setting: PenSetting, controlWidth: Dp, onChange: (PenSetting) -> Unit) {
    val width: @Composable () -> Unit = {
        WidthControl(
            pen = pen, color = setting.strokeColor(), width = setting.strokeSize,
            onWidth = { onChange(setting.withWidth(it)) }, controlWidth = controlWidth, nib = setting.nibFor(pen),
        )
    }
    if (pen != Pen.FOUNTAIN) return width()
    Column(Modifier.width(controlWidth), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NibRow(FountainNib.of(setting.nib), setting.strokeColor()) { onChange(setting.copy(nib = it.name)) }
        width()
        PartSlider("Variation", setting.variation, 0f..1f) { onChange(setting.copy(variation = it)) }
        PartSlider("Opacity", setting.opacity, ToolDefaults.MIN_OPACITY..1f) { onChange(setting.copy(opacity = it)) }
    }
}

/** The nibs side by side, each with a few letters' worth of its own line. */
@Composable
private fun NibRow(chosen: FountainNib, color: Int, onChoose: (FountainNib) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (nib in FountainNib.entries) {
            val isChosen = nib == chosen
            val shape = RoundedCornerShape(8.dp)
            Column(
                Modifier
                    .weight(1f)
                    .height(NIB_HEIGHT)
                    .background(Color.White, shape)
                    .border(if (isChosen) 2.dp else 1.dp, if (isChosen) INK else BORDER, shape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${nib.label} nib"; selected = isChosen; role = Role.RadioButton
                    }
                    .noRippleClickable { onChoose(nib) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Canvas(Modifier.fillMaxWidth().weight(1f)) {
                    val stroke = nibSample(size.width, size.height, 3.dp.toPx(), color or (0xFF shl 24), NibUse(nib), loops = 2)
                    drawIntoCanvas { canvas -> runCatching { drawStroke(canvas.nativeCanvas, stroke, Offset.Zero) } }
                }
                Text(nib.short, fontSize = 12.sp, color = INK, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** Joined loops, as in a written "ll", leaning a little, with a hand's pressure and pace. */
internal fun nibSample(width: Float, height: Float, penWidth: Float, color: Int, use: NibUse, loops: Int): Stroke {
    val rise = (height / 2 - penWidth * 1.2f).coerceAtLeast(height * 0.12f)
    val room = width - penWidth * 4
    val steps = loops * 40
    val points = (0..steps).map { i ->
        val turn = i / 40f * 2 * PI.toFloat()
        val up = cos(turn) // 1 at the foot of a loop
        StrokePoint(
            x = penWidth * 2 + room * i / steps - room / loops * 0.28f * sin(turn) - up * rise * 0.22f + rise * 0.22f * (1 - 2f * i / steps),
            y = height / 2 + rise * up,
            // Harder on the way down, which is where the turn is past its top
            pressure = 1700f - 500f * sin(turn), dt = (i * 9).toUShort()
        )
    }
    return Stroke(
        size = penWidth, pen = Pen.FOUNTAIN, color = color, maxPressure = 4096,
        top = 0f, bottom = height, left = 0f, right = width, points = points, pageId = "preview"
    ).writtenWith(use)
}

/** A slider for a part of a whole, in steps of 5%; saved when it is let go, as the width is. */
@Composable
private fun PartSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    val shownState = remember(value) { mutableStateOf(value.coerceIn(range.start, range.endInclusive)) }
    var shown by shownState
    val commit by rememberUpdatedState { onValue(shown) }
    fun snap(v: Float) = ((v * 20).roundToInt() / 20f).coerceIn(range.start, range.endInclusive)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = LABEL, modifier = Modifier.width(60.dp))
        Canvas(
            Modifier
                .weight(1f)
                .height(40.dp)
                .padding(horizontal = 4.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = "${(shown * 100).roundToInt()}%"
                    progressBarRangeInfo = ProgressBarRangeInfo(shown, range, steps = 0)
                    setProgress { v -> shown = snap(v); commit(); true }
                }
                .pointerInput(shownState) {
                    val inset = 12.dp.toPx()
                    followTouch(onEnd = { commit() }) { x, _ ->
                        val f = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                        shown = snap(range.start + f * (range.endInclusive - range.start))
                    }
                }
        ) {
            val inset = 12.dp.toPx()
            val cy = size.height / 2
            drawLine(TRACK, Offset(inset, cy), Offset(size.width - inset, cy), 4.dp.toPx(), StrokeCap.Round)
            val x = inset + (shown - range.start) / (range.endInclusive - range.start) * (size.width - 2 * inset)
            drawCircle(Color.Black.copy(alpha = 0.55f), 11.dp.toPx(), Offset(x, cy))
            drawCircle(Color.White, 9.5.dp.toPx(), Offset(x, cy))
        }
        Text("${(shown * 100).roundToInt()}%", fontSize = 13.sp, color = LABEL, modifier = Modifier.width(38.dp))
    }
}

private val NIB_HEIGHT = 56.dp
private val INK = Color(0xFF202124)
private val LABEL = Color(0xFF444444)
private val TRACK = Color(0xFF9E9E9E)
private val BORDER = Color(0xFFD0D0D0)
