package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.editor.state.Mode
import com.boox.day.R
import com.boox.day.data.datastore.BUTTON_SIZE
import com.boox.day.editor.tools.DrawingTools
import com.boox.day.editor.tools.ToolShape
import com.boox.day.editor.utils.Pen
import com.boox.day.ui.convertDpToPixel
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme

/**
 * Drawing tools dropdown button.
 * Shows the currently selected pen with a dropdown to switch between pen types.
 * Color/size editing is handled separately via ToolSettingsIndicator -> StrokeMenu.
 * Mutually exclusive with other mode buttons.
 *
 * Behavior (matches EraserToolsButton):
 * - 1st tap (not in Draw mode): Activates Draw mode with current pen, highlights button
 * - 1st tap (already in Draw mode): Opens the tool tray (DrawingToolTray), highlights button
 * - 2nd tap (menu open): Closes menu
 */
@Composable
fun DrawingToolsButton(
    currentPen: Pen,
    currentColor: Int,
    /** The colour each tool writes with now, for the tool tray */
    colorOf: (Pen) -> Int = { currentColor },
    currentMode: Mode,
    onPenSelect: (pen: Pen, fromMenu: Boolean) -> Unit,
    onActivate: () -> Unit = {},  // Called on every tap to highlight button
    onMenuOpenChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }
    var pickedPen by remember { mutableStateOf<Pen?>(null) }

    // A pick takes effect once the popup has left (see EraserToolsButton).
    LaunchedEffect(showMenu) {
        onMenuOpenChange?.invoke(showMenu)
        if (!showMenu) {
            pickedPen?.let { onPenSelect(it, true) }
            pickedPen = null
        }
    }

    Box(modifier = modifier) {
        ToolbarButton(
            iconId = toolbarIconFor(DrawingTools.forPen(currentPen).shape),
            isSelected = isActive,
            penColor = Color(currentColor),
            onSelect = {
                if (isActive) {
                    // Button already highlighted: toggle pen-type menu
                    showMenu = !showMenu
                } else {
                    // Button not highlighted: highlight and ensure Draw mode, NO menu
                    onActivate()
                    onPenSelect(currentPen, false)
                }
            },
            hasDropdown = true,
            contentDescription = "Drawing tools"
        )

        if (showMenu) {
            Popup(
                offset = IntOffset(0, convertDpToPixel(EInkTheme.PopupMenu.offsetY, context).toInt()),
                onDismissRequest = { showMenu = false },
                properties = PopupProperties(focusable = true),
                alignment = Alignment.TopStart
            ) {
                // The tool tray (Dec 2026): every tool drawn as itself; a pick applies once the popup has gone
                DrawingToolTray(
                    selected = currentPen,
                    colorOf = colorOf,
                    onPick = { pen ->
                        pickedPen = pen
                        showMenu = false
                    }
                )
            }
        }
    }
}

/** The toolbar's own icon for each tool: a line icon, like the rest of the toolbar. */
internal fun toolbarIconFor(shape: ToolShape): Int = when (shape) {
    ToolShape.PEN -> R.drawable.stylus_pen_40px
    ToolShape.FOUNTAIN_PEN -> R.drawable.stylus_fountain_pen_40px
    ToolShape.MARKER -> R.drawable.stylus_highlighter_40px
    ToolShape.HIGHLIGHTER -> R.drawable.stylus_highlighter_flat_40px
    ToolShape.PENCIL -> R.drawable.stylus_pencil_40px
    ToolShape.BRUSH -> R.drawable.stylus_brush_40px
}
