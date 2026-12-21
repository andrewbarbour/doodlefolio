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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.semantics.selected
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
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.tools.NamedColor
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.ColorPalette
import com.boox.day.ui.noRippleClickable


/**
 * What the picker can do with the tool's palette edits (Dec 2026, colour picker redesign stage 8;
 * owner, 21 Dec 2026): any palette's colours can be changed for this tool. [onEditColor]: give
 * [palette]'s colour number [Int] a new colour. [onReset]: [palette]'s original colours again.
 */
class PaletteEditActions(
    val onEditColor: (palette: ColorPalette, index: Int, argb: Int) -> Unit,
    val onReset: (palette: ColorPalette) -> Unit,
)

/**
 * The colour picker (Dec 2026, colour picker redesign stages 4 to 8): a small panel anchored to the
 * colour wheel: the colour in use, the palette (with a selector for the tool's palettes), Edit
 * colours, and a custom colour. A pick changes the tool in hand at once and the panel stays open,
 * so the colour in use shows the change; changing palette changes only the swatches; the palettes
 * are listed in [palettes] order. It closes with × or a tap outside, which is not drawn on the
 * page. The custom colour editor (stage 7) opens in its place, for a one-off colour or for one of
 * the palette's colours while they are being edited.
 */
@Composable
fun ColorPickerPopup(
    currentColor: Int,
    toolName: String,
    palette: ColorPalette,
    onPaletteChange: (ColorPalette) -> Unit,
    onPick: (Int) -> Unit,
    onPenWidth: () -> Unit,
    onDismiss: () -> Unit,
    palettes: List<ColorPalette> = BuiltInPalettes.all,
    edits: PaletteEditActions? = null,
    widthControl: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val position = with(density) { AnchoredPanelPosition(margin = 8.dp.roundToPx(), gap = 6.dp.roundToPx()) }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        // Which colour the editor is open for: ONE_OFF, or one of the palette's colours
        var editorFor by remember { mutableStateOf<Int?>(null) }
        // Editing the palette's colours; choosing another palette ends it
        var editing by remember(palette.id) { mutableStateOf(false) }
        val slot = editorFor
        when {
            slot == ONE_OFF -> CustomColorEditor(
                initialColor = currentColor,
                toolName = toolName,
                onApply = { onPick(it); editorFor = null },
                onCancel = { editorFor = null }
            )
            slot != null && edits != null && slot in palette.colors.indices -> CustomColorEditor(
                initialColor = palette.colors[slot].argb,
                toolName = toolName,
                title = "Edit colour",
                subtitle = "Colour ${slot + 1} of ${palette.name}",
                onApply = { edits.onEditColor(palette, slot, it); editorFor = null },
                onCancel = { editorFor = null }
            )
            else -> ColorPickerPanel(
                currentColor, toolName, palette, onPaletteChange, onPick, onPenWidth, onDismiss,
                palettes = palettes,
                onCustomColor = { editorFor = ONE_OFF },
                edits = edits,
                widthControl = widthControl,
                editing = editing,
                onEditingChange = { editing = it },
                onEditColor = { editorFor = it },
            )
        }
    }
}

private const val ONE_OFF = -1

@Composable
fun ColorPickerPanel(
    currentColor: Int,
    toolName: String,
    palette: ColorPalette,
    onPaletteChange: (ColorPalette) -> Unit,
    onPick: (Int) -> Unit,
    onPenWidth: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    palettes: List<ColorPalette> = BuiltInPalettes.all,
    onCustomColor: (() -> Unit)? = null,
    widthControl: (@Composable () -> Unit)? = null,
    edits: PaletteEditActions? = null,
    editing: Boolean = false,
    onEditingChange: (Boolean) -> Unit = {},
    onEditColor: (Int) -> Unit = {},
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
                Text(BuiltInPalettes.nameOf(currentColor, palette), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK)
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

        // 2. The palette: which one, then its colours
        SectionTitle("Palette")
        PaletteSelector(palettes, palette, onPaletteChange)
        val hint = when {
            editing -> "Tap a colour to change it"
            palette.edited -> "Edited for the $toolName"
            else -> palette.description
        }
        hint?.let {
            Text(it, fontSize = 12.sp, color = if (editing) INK else MUTED, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
        }
        if (editing) {
            SwatchGrid(palette.colors, currentColor, onPick, columns = PALETTE_COLUMNS, onPickAt = onEditColor, editing = true)
        } else {
            SwatchGrid(palette.colors, currentColor, onPick, columns = PALETTE_COLUMNS)
        }

        // 3. Edit this palette's colours for the tool (stage 8)
        edits?.let { EditColoursRow(it, palette, editing, onEditingChange) }

        // The width of the tool's colour, with a preview (stage 9)
        if (!editing) widthControl?.let { Box(Modifier.padding(top = 8.dp)) { it() } }

        // 4. Custom colour: a one-off colour from the custom colour editor (stage 7)
        if (!editing) {
            val tint = if (onCustomColor != null) INK else MUTED
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .semantics(mergeDescendants = true) { role = Role.Button; if (onCustomColor == null) disabled() }
                    .noRippleClickable { onCustomColor?.invoke() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(Modifier.size(SWATCH)) {
                    val r = 15.dp.toPx()
                    drawCircle(tint, r, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                    val arm = 6.dp.toPx()
                    drawLine(tint, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), 1.5.dp.toPx())
                    drawLine(tint, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), 1.5.dp.toPx())
                }
                Column(Modifier.padding(start = 8.dp)) {
                    Text("Custom colour…", fontSize = 15.sp, color = tint)
                    Text("A one-off colour, not saved in a palette", fontSize = 12.sp, color = MUTED)
                }
            }

            // Without a width control, width is in the pen size & colour menu
            if (widthControl == null) Row(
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
}

/**
 * Under the swatches: Edit colours; while editing, Done and (once edited) Reset to original, which
 * a second tap confirms.
 */
@Composable
private fun EditColoursRow(edits: PaletteEditActions, palette: ColorPalette, editing: Boolean, onEditingChange: (Boolean) -> Unit) {
    var confirming by remember(palette.id, editing, palette.edited) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!editing) {
            ActionButton("Edit colours…", Modifier.weight(1f)) { onEditingChange(true) }
        } else {
            ActionButton("Done", Modifier.weight(1f), strong = true) { onEditingChange(false) }
            if (palette.edited) {
                ActionButton(if (confirming) "Tap again to reset" else "Reset to original", Modifier.weight(1.4f), danger = true) {
                    if (!confirming) confirming = true else edits.onReset(palette)
                }
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, modifier: Modifier, strong: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val color = if (danger) DANGER else INK
    Box(
        modifier
            .height(44.dp)
            .background(if (strong) color else Color.White, shape)
            .border(1.dp, if (strong) color else CHIP_BORDER, shape)
            .semantics { role = Role.Button }
            .noRippleClickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 14.sp, color = if (strong) Color.White else color, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/**
 * The palettes side by side, scrolled to the chosen one: each a chip with a miniature of its colours
 * and its name, the chosen one with a dark border. One tap changes the swatches below.
 */
@Composable
private fun PaletteSelector(palettes: List<ColorPalette>, selected: ColorPalette, onSelect: (ColorPalette) -> Unit) {
    val scroll = rememberScrollState()
    val chipPx = with(LocalDensity.current) { (CHIP_WIDTH + CHIP_GAP).roundToPx() }
    LaunchedEffect(Unit) {
        // The chosen chip in view, the one before it peeking in
        scroll.scrollTo((palettes.indexOf(selected).coerceAtLeast(0) * chipPx - chipPx / 2).coerceAtLeast(0))
    }
    Row(
        Modifier.horizontalScroll(scroll).padding(end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP)
    ) {
        for (palette in palettes) {
            val isSelected = palette.id == selected.id
            val chipShape = RoundedCornerShape(8.dp)
            Column(
                Modifier
                    .width(CHIP_WIDTH)
                    .height(56.dp)
                    .border(if (isSelected) 2.dp else 1.dp, if (isSelected) INK else CHIP_BORDER, chipShape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = listOfNotNull(palette.name + if (palette.edited) ", edited" else "", palette.description).joinToString(": ")
                        this.selected = isSelected
                        role = Role.RadioButton
                    }
                    .noRippleClickable { onSelect(palette) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PaletteMiniature(palette)
                Spacer(Modifier.height(4.dp))
                Text(
                    // An edited palette: a pencil after its name
                    if (palette.edited) "${palette.name} \u270E" else palette.name,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = INK,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A palette's colours as two rows of small dots, light ones outlined. */
@Composable
internal fun PaletteMiniature(palette: ColorPalette, modifier: Modifier = Modifier) {
    val perRow = (palette.colors.size + 1) / 2
    Canvas(modifier.width(MINI_DOT * perRow + 2.dp * (perRow - 1)).height(MINI_DOT * 2 + 2.dp)) {
        val d = MINI_DOT.toPx()
        val step = d + 2.dp.toPx()
        palette.colors.forEachIndexed { i, color ->
            val centre = Offset((i % perRow) * step + d / 2, (i / perRow) * step + d / 2)
            drawCircle(Color(color.argb).copy(alpha = 1f), d / 2, centre)
            if (InkColors.isLight(color.argb)) drawCircle(CHIP_BORDER, d / 2, centre, style = Stroke(0.75.dp.toPx()))
        }
    }
}

/**
 * Swatches [columns] to a row, spread across the panel (owner, 20 Dec 2026), the tool's colour
 * ringed. [editing]: the palette's colours being edited: no ring, and a tap gives [onPickAt]
 * the colour's number instead of picking it.
 */
@Composable
private fun SwatchGrid(
    colors: List<NamedColor>,
    currentColor: Int,
    onPick: (Int) -> Unit,
    columns: Int = COLUMNS,
    onPickAt: ((Int) -> Unit)? = null,
    editing: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        colors.withIndex().chunked(columns).forEach { row ->
            Row(Modifier.width(SWATCH * COLUMNS)) {
                for ((index, color) in row) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        val selected = !editing && InkColors.sameColor(color.argb, currentColor)
                        val shown = if (editing) color.copy(name = "Change ${color.name}") else color
                        Swatch(shown, selected, SWATCH, diameter = 30.dp) {
                            if (onPickAt != null) onPickAt(index) else onPick(color.argb)
                        }
                        if (editing) Canvas(Modifier.size(SWATCH)) {
                            // A dashed ring: this colour can be changed
                            drawCircle(INK, 19.dp.toPx(), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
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
private const val PALETTE_COLUMNS = 4
/** Each swatch's target: 48 dp, a full finger or stylus target. */
private val SWATCH: Dp = 48.dp
/** Six swatches and the padding: about a third of a portrait tablet. */
val PANEL_WIDTH: Dp = SWATCH * COLUMNS + 20.dp
private val INK = Color(0xFF202124)
private val MUTED = Color(0xFF6B6B6B)
private val PANEL_BORDER = Color(0xFFBDBDBD)
private val DANGER = Color(0xFFB3261E)
private val CHIP_BORDER = Color(0xFFD0D0D0)
/** Room for "Coloured Pencil" at 11 sp and a miniature of 12 colours. */
private val CHIP_WIDTH: Dp = 92.dp
private val CHIP_GAP: Dp = 6.dp
private val MINI_DOT: Dp = 9.dp
