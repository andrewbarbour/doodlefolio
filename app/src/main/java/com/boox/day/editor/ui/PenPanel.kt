package com.boox.day.editor.ui

import android.os.Build
import android.view.InputDevice
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.boox.day.ocr.PenPoint
import com.boox.day.ocr.PenReader
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * The writing half of the panel under a card (29 Dec 2026), beside the keyboard in CardKeyboard.kt. The
 * pen writes in a large empty area, and after a pause the writing becomes text at the cursor. The bar
 * above it is the same for writing and typing: Write, Type, Speak, today's date, Hide.
 */

/** The bar over the keys or the writing area. */
internal val PANEL_BAR_HEIGHT = 48.dp

/** Today's date as the panel and the notes write it: 2026.12.29 */
internal fun panelDate(day: LocalDate): String = day.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))

/** What the pen has written and is not text yet. */
internal class PenWriting(private val typing: CardTyping) {
    private class Line(first: PenPoint) {
        val points = arrayListOf(first)
        val path = Path().apply { moveTo(first.x, first.y); lineTo(first.x + 0.1f, first.y) }  // a dot shows too
    }

    private val lines = ArrayList<Line>()
    private var penDown = false

    /** The field the cursor was in when the writing began. */
    private var into: TypingTarget? = null

    /** The words in [lines]; null until they are read. */
    private var words: String? = null

    /** Waits for the words: what was tapped before they were read. */
    private val afterwards = ArrayList<() -> Unit>()

    /** Counts up with each change to the writing. */
    private val changes = MutableStateFlow(0)

    /** Read while drawing, so a new point draws again without building the panel again. */
    private var drawn by mutableIntStateOf(0)

    var empty by mutableStateOf(true)
        private set

    /** The last writing could not be read. */
    var unread by mutableStateOf(false)
        private set

    var width = 1f
    var height = 1f

    fun paths(): List<Path> {
        drawn
        return lines.map { it.path }
    }

    fun down(p: PenPoint) {
        if (lines.isEmpty()) into = typing.target
        penDown = true
        lines += Line(p)
        empty = false
        unread = false
        changed()
    }

    fun move(p: PenPoint) {
        val line = lines.lastOrNull() ?: return
        line.points += p
        line.path.lineTo(p.x, p.y)
        drawn++
    }

    fun up() {
        penDown = false
        changed()
    }

    /** Takes the last pen stroke away; false when there is none. */
    fun undo(): Boolean {
        if (lines.isEmpty()) return false
        lines.removeAt(lines.lastIndex)
        penDown = false
        empty = lines.isEmpty()
        changed()
        return true
    }

    /** Takes all of the writing away; false when there is none. */
    fun clear(): Boolean {
        if (lines.isEmpty()) return false
        lines.clear()
        penDown = false
        empty = true
        changed()
        return true
    }

    private fun changed() {
        words = null
        drawn++
        changes.value++
    }

    /** Puts the writing into the field now, without waiting for the pause, and then does [next]. */
    fun finish(next: () -> Unit = {}) {
        when {
            lines.isEmpty() -> next()
            words != null -> { insert(); next() }
            else -> afterwards += next
        }
    }

    /**
     * [finish] for a tap that may close the card: the words can't come later, as their field may be gone.
     * When they aren't read yet the tap waits for them, for a moment at most.
     */
    fun finishNow() {
        if (penDown || lines.isEmpty()) return  // a hand on the card while the pen is still writing
        if (words == null) words = runBlocking(Dispatchers.Default) { withTimeoutOrNull(READ_MS) { read() } }
        finish()
    }

    private suspend fun read(): String {
        val field = into?.read?.invoke()
        val before = field?.let { it.text.take(it.selection.min) }.orEmpty()
        return CardTyping.readPen(lines.map { it.points.toList() }, width, height * LINE_SPACING, before)
    }

    private fun insert() {
        val read = words.orEmpty()
        val field = into
        clear()
        unread = read.isEmpty()
        if (read.isNotEmpty() && field != null) typing.typeIn(field) { writeInto(it, read) }
    }

    /**
     * Reads the writing each time the pen lifts, and puts it into the field after a pause. Reading at once
     * means that the words are there when the next thing is tapped before the pause is over.
     */
    suspend fun readAsWritten() = changes.collectLatest {
        if (lines.isEmpty() || penDown) {
            if (lines.isEmpty()) runAfterwards()
            return@collectLatest
        }
        delay(SETTLE_MS)
        words = read()
        if (afterwards.isEmpty()) delay(PAUSE_MS - SETTLE_MS)
        insert()
        runAfterwards()
    }

    private fun runAfterwards() {
        val waiting = afterwards.toList()
        afterwards.clear()
        waiting.forEach { it() }
    }

    private companion object {
        /** With no pen on the area for this long, the writing is done. */
        const val PAUSE_MS = 1000L
        const val SETTLE_MS = 120L
        const val READ_MS = 700L
    }
}

/** No space goes before these. */
private const val CLOSING = ".,;:!?)]}%…"

/**
 * Written [words] in place of the selection or at the cursor, with a space between them and the words
 * beside them (none before a comma or full stop), and a capital at the start of a sentence.
 */
internal fun writeInto(value: TextFieldValue, words: String): TextFieldValue {
    if (words.isEmpty()) return value
    val old = value.text
    val start = value.selection.min.coerceIn(0, old.length)
    val end = value.selection.max.coerceIn(0, old.length)
    val last = old.getOrNull(start - 1)
    val space = if (last == null || last.isWhitespace() || last in "([{" || words.first() in CLOSING) "" else " "
    val lead = old.substring(0, start) + space
    val written = if (startsSentence(TextFieldValue(lead, TextRange(lead.length)))) words.replaceFirstChar { it.uppercase() } else words
    val next = old.getOrNull(end)
    val after = if (next == null || next.isWhitespace() || next in CLOSING) "" else " "
    return TextFieldValue(lead + written + after + old.substring(end), TextRange(lead.length + written.length))
}

/** Write and Type (one of them chosen), then what works with both: Speak, today's date, and Hide. */
@Composable
internal fun PanelBar(typing: CardTyping, modifier: Modifier = Modifier) {
    val today = panelDate(LocalDate.now())
    Row(
        modifier.fillMaxWidth().height(PANEL_BAR_HEIGHT).padding(start = 8.dp, end = 8.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.fillMaxHeight().border(2.dp, EInkTheme.Colors.white, RoundedCornerShape(6.dp))) {
            BarButton(Icons.Default.Create, "Write", chosen = CardTyping.writes) { typing.changeMode(write = true) }
            BarButton(Icons.Default.Keyboard, "Type", chosen = !CardTyping.writes) { typing.changeMode(write = false) }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.width(1.dp).height(24.dp).background(EInkTheme.Colors.white))
        BarButton(Icons.Default.Mic, "Speak") { typing.speak() }
        BarButton(Icons.Default.CalendarToday, today, says = "Insert today's date") { typing.stampToday() }
        Spacer(Modifier.weight(1f))
        BarButton(Icons.Default.ExpandMore, "Hide") { typing.hide() }
    }
}

/** White on the panel's black; the [chosen] one is black on white. [chosen] is null for a button that isn't a choice. */
@Composable
private fun BarButton(icon: ImageVector, label: String, chosen: Boolean? = null, says: String = label, onTap: () -> Unit) {
    val color = if (chosen == true) EInkTheme.Colors.primary else EInkTheme.Colors.white
    Row(
        Modifier.fillMaxHeight()
            .then(if (chosen == true) Modifier.background(EInkTheme.Colors.white, RoundedCornerShape(6.dp)) else Modifier)
            .panelTap(says, chosen, onTap = onTap)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(label, fontSize = EInkTheme.Typography.bodyLarge, fontWeight = FontWeight.Medium, color = color, maxLines = 1)
    }
}

/**
 * A tap that leaves the cursor where it is. It counts when the pen or finger lifts. A finger that stays
 * is a resting hand and does nothing; with [repeats], the pen held down does it again and again.
 */
private fun Modifier.panelTap(says: String, chosen: Boolean? = null, repeats: Boolean = false, onTap: () -> Unit): Modifier = this
    .semantics(mergeDescendants = true) {
        role = if (chosen == null) Role.Button else Role.Tab
        contentDescription = says
        if (chosen != null) selected = chosen
        onClick { onTap(); true }
    }
    .pointerInput(says, repeats) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val quick = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation()?.also { it.consume() } ?: Unit }
            if (quick != null) {
                if (quick !is Unit) onTap()
                return@awaitEachGesture
            }
            if (!repeats || down.type == PointerType.Touch) return@awaitEachGesture
            do onTap() while (withTimeoutOrNull(HOLD_REPEAT_MS) { waitForUpOrCancellation(); true } == null)
        }
    }

private const val HOLD_MS = 500L
private const val HOLD_REPEAT_MS = 80L

/** The area to write in, as tall as the keys, with Undo, Delete, Space and Enter beside it. */
@Composable
internal fun WritingArea(typing: CardTyping, height: Dp) {
    val pen = typing.pen
    var ready by remember { mutableStateOf(CardTyping.penReady()) }
    LaunchedEffect(Unit) {
        while (!ready) {
            delay(1000)
            ready = CardTyping.penReady()
        }
    }
    Row(Modifier.fillMaxWidth().padding(6.dp).height(height), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().background(EInkTheme.Colors.white, RoundedCornerShape(6.dp)).clipToBounds()) {
            if (ready) PenArea(pen)
            val hint = when {
                !ready -> "The handwriting reader is still downloading. It needs the internet once. You can type meanwhile."
                pen.unread -> "That couldn't be read. Write it again."
                pen.empty -> "Write here"
                else -> null
            }
            if (hint != null) Text(
                hint, fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.darkGray,
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp)
            )
        }
        Column(Modifier.width(96.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PadKey("Undo", Icons.AutoMirrored.Filled.Undo) { typing.undo() }
            PadKey("Delete", Icons.AutoMirrored.Filled.Backspace, repeats = true) { typing.deleteWritten() }
            PadKey("Space", null) { pen.finish { typing.type { typeInto(it, " ") } } }
            PadKey("Enter", Icons.AutoMirrored.Filled.KeyboardReturn) { pen.finish { typing.enter() } }
        }
    }
}

@Composable
private fun ColumnScope.PadKey(says: String, icon: ImageVector?, repeats: Boolean = false, onTap: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Box(
        Modifier.weight(1f).fillMaxWidth().background(EInkTheme.Colors.white, RoundedCornerShape(6.dp))
            .panelTap(says, repeats = repeats) { tap() },
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = EInkTheme.Colors.primary, modifier = Modifier.size(26.dp))
        else Text("space", fontSize = EInkTheme.Typography.titleMedium, fontWeight = FontWeight.Medium, color = EInkTheme.Colors.primary)
    }
}

// The lines to write on, in parts of the area's height
private const val WRITING_LINES = 3
private const val LOWEST_LINE = 0.85f
private const val LINE_SPACING = 0.3f

/** Only the pen writes: a hand resting here leaves no marks. */
@Composable
private fun PenArea(pen: PenWriting) {
    // Each place the pen passes as it comes, not once a frame
    val view = LocalView.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) DisposableEffect(view) {
        view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER)
        onDispose { view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE) }
    }
    Canvas(
        Modifier.fillMaxSize()
            .graphicsLayer()  // drawn again on its own, without the card
            .onSizeChanged { pen.width = it.width.toFloat(); pen.height = it.height.toFloat() }
            .semantics { contentDescription = "Writing area" }
            .pointerInput(pen) {
                awaitPointerEventScope {
                    var id: PointerId? = null
                    try {
                        while (true) {
                            for (change in awaitPointerEvent().changes) {
                                val at = PenPoint(change.position.x, change.position.y, change.uptimeMillis)
                                if (change.type == PointerType.Stylus) when {
                                    id == null && change.pressed && !change.previousPressed -> { id = change.id; pen.down(at) }
                                    id != change.id -> {}
                                    change.pressed -> {
                                        for (h in change.historical) pen.move(PenPoint(h.position.x, h.position.y, h.uptimeMillis))
                                        pen.move(at)
                                    }
                                    else -> { id = null; pen.up() }
                                }
                                change.consume()
                            }
                        }
                    } finally {
                        if (id != null) pen.up()  // the area went away under the pen
                    }
                }
            }
    ) {
        for (line in 0 until WRITING_LINES) {
            val y = size.height * (LOWEST_LINE - line * LINE_SPACING)
            drawLine(
                EInkTheme.Colors.gray, Offset(16.dp.toPx(), y), Offset(size.width - 16.dp.toPx(), y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
            )
        }
        val ink = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        for (path in pen.paths()) drawPath(path, EInkTheme.Colors.primary, style = ink)
    }
}
