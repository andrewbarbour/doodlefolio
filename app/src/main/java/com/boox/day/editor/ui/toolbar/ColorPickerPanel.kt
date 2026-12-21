package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.boox.day.editor.tools.FavouriteColors
import com.boox.day.editor.tools.NamedColor
import com.boox.day.editor.tools.WritingPalette
import com.boox.day.ui.noRippleClickable

/**
 * The colour picker (Dec 2026, colour picker redesign stage 4): a small panel anchored to the colour
 * wheel, in four parts: the colour in use, the favourites, the palette and (reserved for the next
 * step) a custom colour. A pick changes the tool in hand at once and the panel stays open, so the
 * colour in use shows the change; it closes with × or a tap outside, which is not drawn on the page.
 */
@Composable
fun ColorPickerPopup(
    currentColor: Int,
    toolName: String,
    onPick: (Int) -> Unit,
    onPenWidth: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val position = with(density) { AnchoredPanelPosition(margin = 8.dp.roundToPx(), gap = 6.dp.roundToPx()) }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        ColorPickerPanel(currentColor, toolName, onPick, onPenWidth, onDismiss)
    }
}

@Composable
fun ColorPickerPanel(
    currentColor: Int,
    toolName: String,
    onPick: (Int) -> Unit,
    onPenWidth: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .width(PANEL_WIDTH)
            .background(Color.White, shape)
            .border(1.dp, PANEL_BORDER, shape)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
    ) {
        // 1. The colour in use, and the explicit close
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(40.dp)) { swatchCircle(currentColor, ring = false, diameter = 36.dp) }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(WritingPalette.nameOf(currentColor), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK)
                Text("$toolName colour", fontSize = 13.sp, color = MUTED)
            }
            Box(
                Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Close colours"; role = Role.Button }
                    .noRippleClickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { Text("✕", fontSize = 20.sp, color = INK) }
        }

        // 2. Favourites
        SectionTitle("Favourites")
        SwatchGrid(FavouriteColors.defaults, currentColor, onPick)

        // 3. The palette
        SectionTitle("Palette")
        SwatchGrid(WritingPalette.colors, currentColor, onPick)

        // 4. Custom colour: the entry point, not yet working (next step)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .height(48.dp)
                .semantics(mergeDescendants = true) { disabled() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(SWATCH)) {
                val r = 15.dp.toPx()
                drawCircle(MUTED, r, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                val arm = 6.dp.toPx()
                drawLine(MUTED, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), 1.5.dp.toPx())
                drawLine(MUTED, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), 1.5.dp.toPx())
            }
            Column(Modifier.padding(start = 8.dp)) {
                Text("Custom colour", fontSize = 15.sp, color = MUTED)
                Text("Coming soon", fontSize = 12.sp, color = MUTED)
            }
        }

        // Width lives in the pen size & colour menu until the tool settings panel comes
        Row(
            Modifier
                .height(48.dp)
                .semantics { role = Role.Button }
                .noRippleClickable(onClick = onPenWidth),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pen width…", fontSize = 15.sp, color = INK)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MUTED,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() }
    )
}

/** Swatches six to a row, the tool's colour ringed. */
@Composable
private fun SwatchGrid(colors: List<NamedColor>, currentColor: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in colors.chunked(COLUMNS)) {
            Row {
                for (color in row) {
                    Swatch(color, FavouriteColors.sameColor(color.argb, currentColor), SWATCH, diameter = 30.dp) { onPick(color.argb) }
                }
            }
        }
    }
}

/**
 * Places the panel under its anchor, centred on it, kept [margin] px inside the window. When there
 * is no room below it goes above the anchor; when there is room for neither, it sits as low as fits.
 */
internal class AnchoredPanelPosition(private val margin: Int, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
    ): IntOffset = placePanel(anchorBounds, windowSize, popupContentSize, margin, gap)
}

internal fun placePanel(anchor: IntRect, window: IntSize, panel: IntSize, margin: Int, gap: Int): IntOffset {
    val maxX = (window.width - panel.width - margin).coerceAtLeast(margin)
    val x = (anchor.center.x - panel.width / 2).coerceIn(margin, maxX)
    val below = anchor.bottom + gap
    val above = anchor.top - gap - panel.height
    val y = when {
        below + panel.height + margin <= window.height -> below
        above >= margin -> above
        else -> (window.height - panel.height - margin).coerceAtLeast(margin)
    }
    return IntOffset(x, y)
}

private const val COLUMNS = 6
/** Each swatch's target: 48 dp, a full finger or stylus target. */
private val SWATCH: Dp = 48.dp
/** Six swatches and the padding: about a third of a portrait tablet. */
val PANEL_WIDTH: Dp = SWATCH * COLUMNS + 20.dp
private val INK = Color(0xFF202124)
private val MUTED = Color(0xFF6B6B6B)
private val PANEL_BORDER = Color(0xFFBDBDBD)
