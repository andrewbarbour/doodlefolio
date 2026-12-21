package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.tools.NamedColor
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme

/**
 * Quick colours on the toolbar (Dec 2026, colour picker redesign stage 3): a row of round swatches,
 * one tap each, and a colour wheel after them for more colours. The toolbar passes the tool's
 * palette, all eight colours, as [colors] (owner, 20 Dec 2026). The tool in hand's colour has a ring
 * around it; a colour not in the row rings the wheel instead, with that colour in its centre. Light
 * colours get a grey outline so they show on the white bar.
 *
 * [widthControl] (stage 9): the width slider and preview. On the toolbar, a tap on the colour the
 * tool already has opens it under the row ([onOpenChange] says when it opens and closes).
 */
@Composable
fun ColorSwatchRow(
    currentColor: Int,
    onPick: (Int) -> Unit,
    onMoreColors: () -> Unit,
    modifier: Modifier = Modifier,
    colors: List<NamedColor> = BuiltInPalettes.EVERYDAY.colors,
    target: Dp = SWATCH_TARGET,
    widthControl: (@Composable () -> Unit)? = null,
    onOpenChange: (Boolean) -> Unit = {},
) {
    val current = InkColors.matching(currentColor, colors)
    var widthOpen by remember { mutableStateOf(false) }
    fun setWidthOpen(value: Boolean) { widthOpen = value; onOpenChange(value) }
    Box(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            for (color in colors) {
                Swatch(color, selected = color == current, target = target) {
                    if (color == current && widthControl != null) setWidthOpen(!widthOpen) else onPick(color.argb)
                }
            }
            MoreColors(currentColor, custom = current == null, target = target, onClick = onMoreColors)
        }
        if (widthOpen && widthControl != null) {
            Popup(
                offset = IntOffset(0, with(LocalDensity.current) { target.roundToPx() }),
                alignment = Alignment.TopStart,
                onDismissRequest = { setWidthOpen(false) },
                properties = PopupProperties(focusable = true)
            ) {
                Box(Modifier.popupPanel()) { widthControl() }
            }
        }
    }
}

/** The swatch row's width on the toolbar: a palette's colours and the wheel. */
fun colorSwatchRowWidth(count: Int = com.boox.day.editor.tools.ColorPalette.SIZE, target: Dp = SWATCH_TARGET): Dp = target * (count + 1)

/**
 * The quick colours folded into one button, for a bar with no room for the row: the tool's colour,
 * which opens the row under it, with [widthControl] (stage 9) under the row. With a width control
 * the row stays open after a pick, so the width can be set; without one, a pick closes it.
 */
@Composable
fun ColorSwatchButton(
    currentColor: Int,
    onPick: (Int) -> Unit,
    onMoreColors: () -> Unit,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    colors: List<NamedColor> = BuiltInPalettes.EVERYDAY.colors,
    widthControl: (@Composable () -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    fun setOpen(value: Boolean) { open = value; onOpenChange(value) }
    Box(modifier) {
        Box(
            Modifier
                .size(EInkTheme.Toolbar.buttonSizeMedium)
                .semantics { contentDescription = "Colours"; role = Role.Button }
                .noRippleClickable { setOpen(!open) },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(EInkTheme.Toolbar.buttonSizeMedium)) { swatchCircle(currentColor, ring = true) }
        }
        if (open) {
            Popup(
                offset = IntOffset(0, with(LocalDensity.current) { EInkTheme.Toolbar.buttonSizeMedium.roundToPx() }),
                alignment = Alignment.TopStart,
                onDismissRequest = { setOpen(false) },
                properties = PopupProperties(focusable = true)
            ) {
                Column(Modifier.popupPanel(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ColorSwatchRow(
                        currentColor = currentColor,
                        colors = colors,
                        onPick = { if (widthControl == null) setOpen(false); onPick(it) },
                        onMoreColors = { setOpen(false); onMoreColors() },
                    )
                    widthControl?.invoke()
                }
            }
        }
    }
}

/** A small pop-up's white card with a grey edge. */
private fun Modifier.popupPanel(): Modifier = this
    .background(EInkTheme.PopupMenu.background, RoundedCornerShape(10.dp))
    .border(EInkTheme.PopupMenu.borderWidth, Color(0xFFBDBDBD), RoundedCornerShape(10.dp))
    .padding(6.dp)


@Composable
internal fun Swatch(
    color: NamedColor, selected: Boolean, target: Dp, diameter: Dp = SWATCH_DIAMETER, onClick: () -> Unit
) {
    Box(
        Modifier
            .size(target)
            .semantics {
                contentDescription = color.name
                this.selected = selected
                role = Role.RadioButton
            }
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(target)) { swatchCircle(color.argb, ring = selected, diameter = diameter) }
    }
}

@Composable
private fun MoreColors(currentColor: Int, custom: Boolean, target: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(target)
            .semantics {
                contentDescription = "More colours"
                selected = custom
                role = Role.Button
            }
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(target)) {
            val r = SWATCH_DIAMETER.toPx() / 2
            if (custom) drawCircle(RING, r + RING_GAP.toPx(), style = Stroke(RING_WIDTH.toPx()))
            drawCircle(Brush.sweepGradient(WHEEL, center), r)
            drawCircle(Color.White, r * 0.58f)
            if (custom) {
                drawCircle(Color(currentColor).copy(alpha = 1f), r * 0.42f)
                if (InkColors.isLight(currentColor)) drawCircle(OUTLINE, r * 0.42f, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

/** A round swatch at the centre: the colour, an outline when light, a ring when [ring]. */
internal fun DrawScope.swatchCircle(argb: Int, ring: Boolean, diameter: Dp = SWATCH_DIAMETER) {
    val r = diameter.toPx() / 2
    if (ring) drawCircle(RING, r + RING_GAP.toPx(), style = Stroke(RING_WIDTH.toPx()))
    drawCircle(Color(argb).copy(alpha = 1f), r)
    if (InkColors.isLight(argb)) drawCircle(OUTLINE, r, style = Stroke(1.dp.toPx()))
}

/** Each swatch's touch area: 36 dp, a comfortable stylus target that keeps the row compact. */
val SWATCH_TARGET = 36.dp
private val SWATCH_DIAMETER = 24.dp
private val RING_GAP = 4.dp
private val RING_WIDTH = 2.dp
private val RING = Color(0xFF202124)
private val OUTLINE = Color(0xFF9E9E9E)
private val WHEEL = listOf(
    Color(0xFFE53935), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF00ACC1),
    Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFFE53935)
)
