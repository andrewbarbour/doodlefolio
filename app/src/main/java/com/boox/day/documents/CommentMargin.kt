package com.boox.day.documents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val MARGIN_WIDTH = 260.dp
/** Room left of the comments, for the lines to their icons. */
private val GUTTER = 16.dp
private val GAP = 8.dp

/**
 * The comments beside the page (28 Dec 2026, owner): each level with its icon, with a line to it,
 * for the part of the page in view. They follow the page as it moves. A tap opens the comment.
 */
@Composable
internal fun CommentMargin(session: ReviewSession) {
    BoxWithConstraints(Modifier.width(MARGIN_WIDTH).fillMaxHeight().background(Color.White)) {
        val height = constraints.maxHeight
        val inView by remember(session, height) {
            derivedStateOf { session.comments.filter { it.y * session.pageScale + session.pageTop in 0f..height.toFloat() } }
        }
        if (inView.isEmpty()) Text(
            if (session.comments.isEmpty()) "No comments on this page." else "No comments on this part of the page.",
            fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary, modifier = Modifier.padding(16.dp)
        ) else {
            val scroll = rememberScrollState()
            Layout(
                content = {
                    for (note in inView) key(note.id) {
                        CommentNote(note.content) { session.card = ReviewSession.Card.Note(note) }
                    }
                    // Drawn under nothing: the lines run in the gutter only
                    for (note in inView) key("line", note.id) { Box(Modifier.leader()) }
                },
                modifier = Modifier.fillMaxWidth().verticalScroll(scroll)
            ) { measurables, constraints ->
                val gutter = GUTTER.roundToPx()
                val width = constraints.maxWidth
                val notes = measurables.take(inView.size).map { it.measure(Constraints.fixedWidth(width - gutter - GAP.roundToPx())) }
                val icons = inView.map { (it.y * session.pageScale + session.pageTop).roundToInt() }
                val half = 20.dp.roundToPx() // the first line of a comment is what sits level with its icon
                val tops = placeComments(icons.map { it - half }, notes.map { it.height }, height, GAP.roundToPx())
                val total = max(height, tops.last() + notes.last().height)
                layout(width, total) {
                    notes.forEachIndexed { i, note -> note.place(gutter, tops[i]) }
                    measurables.drop(inView.size).forEachIndexed { i, line ->
                        val from = icons[i] + scroll.value
                        val to = tops[i] + min(half, notes[i].height / 2)
                        // Its height is the climb or the drop; one that climbs is turned over
                        val placed = line.measure(Constraints.fixed(gutter, max(1, kotlin.math.abs(to - from))))
                        placed.placeWithLayer(0, min(from, to)) { scaleY = if (to < from) -1f else 1f }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(EInkTheme.Colors.primary))
    }
}

private fun Modifier.leader() = drawBehind {
    drawLine(Color.DarkGray, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = 1.5.dp.toPx())
}

@Composable
private fun CommentNote(text: String, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Text(
        text, fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary, maxLines = 8, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().background(Color.White, shape).border(1.dp, EInkTheme.Colors.primary, shape)
            .noRippleClickable(onClick = onOpen).padding(10.dp)
    )
}

/**
 * The top of each comment, given where it [wanted] to be: pushed down past the one above it, then up
 * from the bottom of [height]. When they don't all fit, one under the other from the top.
 */
internal fun placeComments(wanted: List<Int>, heights: List<Int>, height: Int, gap: Int): List<Int> {
    val tops = wanted.toIntArray()
    val fits = heights.sum() + gap * (heights.size - 1) <= height
    var free = 0
    for (i in tops.indices) {
        tops[i] = if (fits) max(tops[i], free) else free
        free = tops[i] + heights[i] + gap
    }
    if (fits) {
        var floor = height
        for (i in tops.indices.reversed()) {
            tops[i] = min(tops[i], floor - heights[i])
            floor = tops[i] - gap
        }
    }
    return tops.toList()
}
