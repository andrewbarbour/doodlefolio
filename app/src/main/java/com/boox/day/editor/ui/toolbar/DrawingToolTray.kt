package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boox.day.editor.tools.DrawingTool
import com.boox.day.editor.tools.DrawingTools
import com.boox.day.editor.utils.Pen
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme

/**
 * The tool tray (Dec 2026, colour picker redesign stage 2): every drawing tool side by side, drawn as
 * the instrument it is, with its tip in the colour it will write. One tap picks a tool, which comes
 * back with its own last colour, width and opacity. The tool in hand stands a little higher, with
 * its name in bold and a short line under it: no animation, no fill.
 *
 * [colorOf]: the colour a tool would write with now. [tools]: DrawingTools.all; a new tool there
 * appears here.
 */
@Composable
fun DrawingToolTray(
    selected: Pen,
    colorOf: (Pen) -> Int,
    onPick: (Pen) -> Unit,
    modifier: Modifier = Modifier,
    tools: List<DrawingTool> = DrawingTools.all,
    slotWidth: Dp = trayslotWidth(tools.size),
) {
    val inHand = DrawingTools.forPen(selected)
    Row(
        modifier = modifier
            .background(EInkTheme.PopupMenu.background, RoundedCornerShape(TRAY_CORNER))
            .border(EInkTheme.PopupMenu.borderWidth, TRAY_BORDER, RoundedCornerShape(TRAY_CORNER))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (tool in tools) {
            val isInHand = tool == inHand
            // The tool in hand shows the pen it is (an older coloured ballpoint has its own colour)
            val ink = Color(colorOf(if (isInHand) selected else tool.pen))
            ToolSlot(tool, ink, isInHand, slotWidth) { onPick(tool.pen) }
        }
    }
}

@Composable
private fun ToolSlot(tool: DrawingTool, ink: Color, isInHand: Boolean, width: Dp, onClick: () -> Unit) {
    val picture = remember(tool.shape, ink) { ToolIllustrations.build(tool.shape, ink) }
    Column(
        modifier = Modifier
            .width(width)
            .semantics(mergeDescendants = true) {
                selected = isInHand
                role = Role.RadioButton
            }
            .noRippleClickable(onClick = onClick)
            .padding(top = RAISE + 6.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        Image(
            painter = rememberVectorPainter(picture),
            contentDescription = null,
            modifier = Modifier
                .width(ILLUSTRATION_WIDTH)
                .height(ILLUSTRATION_WIDTH * 4)
                .offset(y = if (isInHand) -RAISE else 0.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = tool.label,
            fontSize = 13.sp,
            fontWeight = if (isInHand) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isInHand) EInkTheme.Colors.primary else EInkTheme.Colors.darkGray,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(22.dp)
                .height(3.dp)
                .background(if (isInHand) EInkTheme.Colors.primary else Color.Transparent, RoundedCornerShape(2.dp))
        )
    }
}

/** Slots as wide as fits the screen: 84 dp, down to 60 dp on a phone. */
@Composable
private fun trayslotWidth(count: Int): Dp {
    val screen = LocalConfiguration.current.screenWidthDp
    return ((screen - 40) / count.coerceAtLeast(1)).coerceIn(60, 84).dp
}

private val ILLUSTRATION_WIDTH = 26.dp
private val RAISE = 14.dp
private val TRAY_CORNER = 10.dp
private val TRAY_BORDER = Color(0xFFBDBDBD)
