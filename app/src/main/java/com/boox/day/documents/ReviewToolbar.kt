package com.boox.day.documents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.boox.day.R
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.datastore.CustomPaletteStore
import com.boox.day.editor.state.Mode
import com.boox.day.editor.tools.DrawingTools
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.tools.PaletteEdits
import com.boox.day.editor.tools.ToolPalettes
import com.boox.day.editor.tools.nibFor
import com.boox.day.editor.tools.strokeColor
import com.boox.day.editor.tools.withColor
import com.boox.day.editor.tools.withWidth
import com.boox.day.editor.ui.toolbar.ColorPickerPopup
import com.boox.day.editor.ui.toolbar.ColorSwatchButton
import com.boox.day.editor.ui.toolbar.DrawingToolsButton
import com.boox.day.editor.ui.toolbar.LineControl
import com.boox.day.editor.ui.toolbar.PANEL_WIDTH
import com.boox.day.editor.ui.toolbar.PaletteEditActions
import com.boox.day.editor.ui.toolbar.ToolbarButton
import com.boox.day.editor.ui.toolbar.WIDTH_CONTROL_WIDTH
import com.boox.day.editor.ui.toolbar.WidthControl
import com.boox.day.editor.utils.Pen
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme

/*
 * The open document's toolbar (Dec 2026): the main toolbar's own parts (tool tray, colours, width),
 * so the tools are chosen the same way. The settings are the documents' own: a red pen here leaves
 * the planner's pen alone. Edited palettes are shared.
 */

/** The bar's height: taller than its buttons, so Home and Documents are easy to hit at the screen's edge. */
internal val REVIEW_BAR_HEIGHT = 56.dp

/**
 * The two ways out of a document, named and the full height of the bar: Home is the planner (or the
 * task the document was opened from), Documents is the list. They take a finger even while the app
 * only takes the pen, as the page does.
 */
@Composable
internal fun ExitButtons(onHome: () -> Unit, onDocuments: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) { onDispose { PenOnlyTouch.documentExit = null } }
    Row(
        Modifier.height(REVIEW_BAR_HEIGHT)
            .onGloballyPositioned { at ->
                val window = IntArray(2).also(view::getLocationOnScreen)
                val b = at.boundsInWindow()
                PenOnlyTouch.documentExit = android.graphics.RectF(b.left + window[0], b.top + window[1], b.right + window[0], b.bottom + window[1])
            }
    ) {
        ExitButton(R.drawable.home, "Home", onHome)
        ExitButton(R.drawable.format_list_bulleted_48px, "Documents", onDocuments)
    }
}

@Composable
private fun ExitButton(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxHeight().noRippleClickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = EInkTheme.Colors.primary, modifier = Modifier.size(28.dp))
        Text(
            label, fontSize = EInkTheme.Typography.bodyMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary,
            maxLines = 1, modifier = Modifier.padding(start = 6.dp)
        )
    }
}

@Composable
internal fun Tools(session: ReviewSession) {
    fun use(tool: ReviewTool) { session.message = null; session.tool = tool }
    DrawingToolsButton(
        currentPen = session.pen,
        currentColor = session.settingOf(session.pen).color,
        colorOf = { session.settingOf(it).color },
        currentMode = Mode.Draw,
        onPenSelect = { pen, _ -> session.usePen(pen); use(ReviewTool.PEN) },
        modifier = Modifier.padding(horizontal = 4.dp),
        isActive = session.tool == ReviewTool.PEN
    )
    Colours(session)
    val others = listOf(
        ReviewTool.TEXT to R.drawable.format_color_text_40px, ReviewTool.COMMENT to R.drawable.ic_comment_add,
        ReviewTool.ERASER to R.drawable.ink_eraser_40px, ReviewTool.LASSO to R.drawable.lasso_select_40px
    )
    for ((tool, icon) in others) ToolbarButton(
        iconId = icon, isSelected = session.tool == tool, onSelect = { use(tool) }, contentDescription = tool.label,
        modifier = Modifier.size(EInkTheme.Toolbar.buttonSizeMedium)
    )
    ToolbarButton(
        iconId = R.drawable.undo_40px, enabled = session.canUndo, onSelect = { session.undo() }, contentDescription = "Undo",
        iconPadding = 4, modifier = Modifier.size(EInkTheme.Toolbar.buttonSizeLarge)
    )
    ToolbarButton(
        iconId = R.drawable.redo_40px, enabled = session.canRedo, onSelect = { session.redo() }, contentDescription = "Redo",
        iconPadding = 4, modifier = Modifier.size(EInkTheme.Toolbar.buttonSizeLarge)
    )
}

/**
 * The colour of the pen in hand, as on the Memos and Tasks toolbars: a tap opens the colours and the
 * width under it. Printed text is marked in the Highlighter's colour.
 */
@Composable
private fun Colours(session: ReviewSession) {
    val context = LocalContext.current
    val pen = session.inkPen
    val setting = session.settingOf(pen)
    var picking by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    val edits = remember(pen, revision) { CustomPaletteStore.editsFor(context, pen) }
    val palette = ToolPalettes.resolve(pen, setting.paletteId, edits)
    val pick: (Int) -> Unit = { session.choose(pen, session.settingOf(pen).withColor(it)) }
    // Printed text is highlighted as high as its line, so there is no width to set
    val hasWidth = session.tool != ReviewTool.TEXT
    fun width(controlWidth: Dp): (@Composable () -> Unit)? = if (!hasWidth) null else ({
        WidthControl(
            pen = pen, color = setting.strokeColor(), width = setting.strokeSize,
            onWidth = { session.choose(pen, session.settingOf(pen).withWidth(it)) }, controlWidth = controlWidth,
            nib = setting.nibFor(pen)
        )
    })
    Box {
        ColorSwatchButton(
            currentColor = setting.color, onPick = pick, onMoreColors = { picking = true }, onOpenChange = {},
            colors = palette.colors,
            widthControl = if (!hasWidth) null else ({ LineControl(pen, setting, WIDTH_CONTROL_WIDTH) { session.choose(pen, it) } })
        )
        if (picking) ColorPickerPopup(
            currentColor = setting.color,
            toolName = DrawingTools.forPen(pen).label,
            palette = palette,
            palettes = ToolPalettes.listFor(pen, edits),
            // Empty rather than none: without one the panel offers the pen size menu
            widthControl = width(PANEL_WIDTH - 20.dp) ?: {},
            edits = PaletteEditActions(
                onEditColor = { edited, index, argb ->
                    CustomPaletteStore.save(context, pen, PaletteEdits.withColor(edited, index, argb))
                    revision++
                    val old = edited.colors.getOrNull(index)?.argb
                    if (old != null && InkColors.sameColor(old, setting.color)) pick(argb)
                },
                onReset = { CustomPaletteStore.reset(context, pen, it.id); revision++ }
            ),
            onPaletteChange = { session.choose(pen, setting.copy(paletteId = it.id)) },
            onPick = pick,
            onPenWidth = {},
            onDismiss = { picking = false }
        )
    }
}
