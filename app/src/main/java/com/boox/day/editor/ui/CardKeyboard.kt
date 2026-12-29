package com.boox.day.editor.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.RectF
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.ocr.PenPoint
import com.boox.day.ocr.PenReader
import com.boox.day.ui.ScreenTopLeft
import com.boox.day.ui.components.keyboardHeight
import com.boox.day.ui.dialogs.VoiceInputDialog
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * The app's own keyboard (15 Dec 2026; full width at the bottom of the screen since 28 Dec 2026). It
 * types at the cursor in the task card, the voice transcript and the document cards, and opens when
 * one of their fields is tapped. The system keyboard stays shut meanwhile. The globe key
 * changes to the system keyboard (other languages, swipe, suggestions) until the keyboard icon on
 * the card brings this one back. The preference "DoodleFolio keyboard" turns this one off altogether.
 *
 * Since 29 Dec 2026 it is one half of a panel: the bar on top changes between these keys and an area to
 * write in with the pen (PenPanel.kt), and has Speak and today's date. The pen in a field only places the
 * cursor. Android's own handwriting in the field, with its toolbar, is left to the system keyboard.
 */

/** One text field the keyboard can type into. */
internal class TypingTarget(
    /** The field's value now. */
    val read: () -> TextFieldValue,
    /** Change the field's value (the field fits the result to its own limits). */
    val edit: ((TextFieldValue) -> TextFieldValue) -> Unit,
    /** Give the field the cursor, if it doesn't have it. */
    val focus: () -> Unit,
    /** The Enter key: a new line in the notes, Done in the title. */
    val enter: () -> Unit,
    /** Today's date from the panel: beside the words at the cursor, unless the field has its own way. */
    val stamp: (TextFieldValue, LocalDate) -> TextFieldValue = { value, day -> dictateInto(value, panelDate(day), atCursor = true) }
)

@OptIn(ExperimentalComposeUiApi::class)
internal class CardTyping {
    private var open by mutableStateOf(false)

    /** The fields on screen that this keyboard types into. Other fields keep the system keyboard. */
    private val fields = mutableStateListOf<TypingTarget>()

    /** The field with the cursor, or the last one that had it. */
    private var current by mutableStateOf<TypingTarget?>(null)

    /** Where keys go before any field has had the cursor: the notes. */
    private var fallback by mutableStateOf<TypingTarget?>(null)

    val target: TypingTarget? get() = current ?: fallback

    /** What the pen has written in the panel. */
    val pen = PenWriting(this)

    /** The voice recorder is open; its words go to the cursor. */
    var listening by mutableStateOf(false)

    /** What Undo in the panel takes back: the field, and its value before and after. */
    private class Change(val field: TypingTarget, val before: TextFieldValue, val after: String)
    private val changes = ArrayList<Change>()

    /** The panel (keys or writing area) is on screen. */
    val showing: Boolean get() = open && !useSystem && fields.isNotEmpty()

    /** The tablet's keyboard is on screen. */
    var systemShowing by mutableStateOf(false)

    /** The keys go to the [fallback] field. */
    val inFallback: Boolean get() = target != null && target === fallback

    fun add(field: TypingTarget, isFallback: Boolean) {
        fields += field
        if (isFallback) fallback = field
    }

    /** The field left the screen; the keyboard closes with it if the cursor was there. */
    fun remove(field: TypingTarget) {
        fields -= field
        if (fallback === field) fallback = null
        if (current === field) {
            current = null
            open = false
        }
    }

    /** [field] got the cursor. That alone doesn't open the keyboard: Android can give a new window's first field the cursor. */
    fun cursorIn(field: TypingTarget) {
        current = field
    }

    /** [field] was tapped, or the card starts with typing in it. */
    fun openFor(field: TypingTarget) {
        current = field
        open = true
    }

    /** Write or Type, in the panel's bar. */
    fun changeMode(write: Boolean) = pen.finish { writes = write }

    fun hide() = pen.finish { open = false }

    fun speak() = pen.finish { listening = true }

    fun stampToday() = pen.finish {
        target?.let { t -> type { t.stamp(it, LocalDate.now()) } }
    }

    /** Delete beside the writing area: the writing that isn't text yet, or else the character before the cursor. */
    fun deleteWritten() {
        if (!pen.clear()) type(::deleteBack)
    }

    /** Undo beside the writing area: the last pen stroke, or else the last change made from the panel. */
    fun undo() {
        if (pen.undo()) return
        val last = changes.lastOrNull() ?: return
        changes.removeAt(changes.lastIndex)
        // Changed some other way since: there is nothing to go back to
        if (last.field !in fields || last.field.read().text != last.after) return changes.clear()
        last.field.focus()
        last.field.edit { last.before }
    }

    /** The keyboard icon on the card, while the app's keyboard is turned on. */
    fun toggle() {
        if (showing) {
            hide()
        } else {
            useSystem = false
            open = true
        }
    }

    /** The globe key. */
    fun changeToSystem() {
        target?.focus?.invoke()
        useSystem = true
    }

    fun type(op: (TextFieldValue) -> TextFieldValue) = typeIn(target, op)

    fun typeIn(field: TypingTarget?, op: (TextFieldValue) -> TextFieldValue) = change(field) { it.edit(op) }

    fun enter() = change(target) { it.enter() }

    private fun change(field: TypingTarget?, how: (TypingTarget) -> Unit) {
        val t = field?.takeIf { it in fields } ?: return
        // The cursor may have moved on to another field while the writing was read
        if (t === target) t.focus()
        val before = t.read()
        how(t)
        val after = t.read().text
        if (after == before.text) return
        changes += Change(t, before, after)
        if (changes.size > 100) changes.removeAt(0)
    }

    /** Holds the text input sessions of a card with [fields] back, unless the system keyboard was chosen. */
    val imeBlocker = object : PlatformTextInputInterceptor {
        override suspend fun interceptStartInputMethod(
            request: PlatformTextInputMethodRequest,
            nextHandler: PlatformTextInputSession
        ): Nothing {
            snapshotFlow { !useSystem && fields.isNotEmpty() }.collectLatest { blocked ->
                if (blocked) awaitCancellation() else nextHandler.startInputMethod(request)
            }
            awaitCancellation()
        }
    }

    companion object {
        private const val KEY = "use_system_keyboard"
        private const val WRITES_KEY = "panel_writes"
        private var prefs: SharedPreferences? = null
        private var systemChosen by mutableStateOf(false)

        /** The system keyboard types: the app's is turned off, or the globe key chose it (kept when the app restarts). */
        var useSystem: Boolean
            get() = systemChosen || !GlobalAppSettings.current.appKeyboard
            private set(value) {
                systemChosen = value
                prefs?.edit()?.putBoolean(KEY, value)?.apply()
            }

        private var writesNow by mutableStateOf(true)

        /** The panel shows the writing area, not the keys (kept when the app restarts). */
        var writes: Boolean
            get() = writesNow
            set(value) {
                writesNow = value
                prefs?.edit()?.putBoolean(WRITES_KEY, value)?.apply()
            }

        // How the panel reads the pen; tests put their own here
        var penReady: () -> Boolean = { PenReader.ready }
        var readPen: suspend (List<List<PenPoint>>, Float, Float, String) -> String = PenReader::read

        /** The app's keyboard was turned on: an earlier globe key no longer counts. */
        fun bringBack(context: Context) {
            load(context)
            useSystem = false
        }

        fun load(context: Context) {
            if (prefs != null) return
            prefs = context.applicationContext.getSharedPreferences("card_keyboard", Context.MODE_PRIVATE)
                .also {
                    systemChosen = it.getBoolean(KEY, false)
                    writesNow = it.getBoolean(WRITES_KEY, true)
                }
        }
    }
}

internal val LocalCardTyping = staticCompositionLocalOf<CardTyping?> { null }

@Composable
internal fun rememberCardTyping(key: Any? = Unit): CardTyping {
    val context = LocalContext.current
    return remember(key) {
        CardTyping.load(context)
        CardTyping()
    }
}

/** Lets the keyboard type into [target] while the field is on screen. Returns the field's
 * interaction source: a tap in the field opens the panel. */
@Composable
internal fun typingField(typing: CardTyping?, target: TypingTarget, isFallback: Boolean = false): MutableInteractionSource {
    val touches = remember { MutableInteractionSource() }
    if (typing != null) {
        DisposableEffect(typing, target) {
            typing.add(target, isFallback)
            onDispose { typing.remove(target) }
        }
        LaunchedEffect(typing, target) {
            touches.interactions.collect { if (it is PressInteraction.Press) typing.openFor(target) }
        }
    }
    return touches
}

/**
 * A card's window: the whole screen, with [content] in the space above the keyboard. The keyboard is
 * in the same window, because a tap in a window of its own would count as outside the card and close
 * it. [onClose] is a tap beside the card; the card itself must take the taps inside it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TypingPopup(
    typing: CardTyping,
    onClose: () -> Unit,
    onBack: () -> Unit = onClose,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    // The main window's system keyboard. The card's own window ends above that keyboard, so it never
    // hears that the keyboard closed and would stay short.
    val screenKeyboard = keyboardHeight()
    LaunchedEffect(typing) { typing.pen.readAsWritten() }
    SideEffect { typing.systemShowing = screenKeyboard > 0.dp }
    Popup(
        popupPositionProvider = ScreenTopLeft,
        onDismissRequest = { typing.pen.finishNow(); onBack() },  // the content fills the window, so this is the Back key only
        properties = PopupProperties(focusable = true, dismissOnBackPress = true)
    ) {
        val systemKeyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(systemKeyboard) {
            snapshotFlow { CardTyping.useSystem }.drop(1).collectLatest { system ->
                if (system) {
                    delay(100)  // after the field's input session has started
                    systemKeyboard?.show()
                } else systemKeyboard?.hide()
            }
        }
        // A field that gets the cursor asks for the system keyboard
        val onlyWhenChosen = remember(systemKeyboard) {
            object : SoftwareKeyboardController {
                override fun show() { if (CardTyping.useSystem) systemKeyboard?.show() }
                override fun hide() { systemKeyboard?.hide() }
            }
        }
        // With the panel, moving the pen in a field must not start Android's own handwriting there
        val touching = LocalViewConfiguration.current
        val noFieldWriting = remember(touching) {
            object : ViewConfiguration by touching {
                override val handwritingSlop get() = Float.MAX_VALUE
            }
        }
        if (typing.listening) VoiceInputDialog(
            onTextReceived = { words ->
                typing.listening = false
                typing.type { dictateInto(it, words, atCursor = true) }
            },
            onDismiss = { typing.listening = false }
        )
        CompositionLocalProvider(
            LocalCardTyping provides typing, LocalSoftwareKeyboardController provides onlyWhenChosen,
            LocalViewConfiguration provides if (CardTyping.useSystem) touching else noFieldWriting
        ) {
            InterceptPlatformTextInput(typing.imeBlocker) {
                Column(
                    Modifier.measureAgainWhenChanged(screenKeyboard).fillMaxSize().padding(bottom = keyboardHeight())
                ) {
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().finishWritingOnTouch(typing).noRippleClickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                        content = content
                    )
                    if (typing.showing) DockedPanel(typing)
                }
            }
        }
    }
}

/** The card was touched: what the pen wrote goes in first, before a button closes the card or the cursor moves. Takes no touches. */
private fun Modifier.finishWritingOnTouch(typing: CardTyping): Modifier = pointerInput(typing) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        typing.pen.finishNow()
    }
}

/**
 * Scrolls the card so that the line with the cursor stays in view, in a field that grows with its text.
 * A field does this by itself only for what the system keyboard types. [on] while the panel is open.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.cursorInView(value: TextFieldValue, style: TextStyle, on: Boolean): Modifier {
    val measurer = rememberTextMeasurer()
    val view = remember { BringIntoViewRequester() }
    var width by remember { mutableStateOf(0) }
    val inside = with(LocalDensity.current) { 16.dp.toPx() }  // between an outlined field's border and its text
    LaunchedEffect(value.text, value.selection, on, width) {
        if (!on || width <= 2 * inside) return@LaunchedEffect
        withFrameNanos { }  // the field has its new height
        val lines = measurer.measure(value.text, style, constraints = Constraints(maxWidth = (width - 2 * inside).toInt()))
        val cursor = lines.getCursorRect(value.selection.end.coerceIn(0, value.text.length))
        view.bringIntoView(Rect(0f, cursor.top, width.toFloat(), cursor.bottom + 2 * inside))
    }
    return this.onSizeChanged { width = it.width }.bringIntoViewRequester(view)
}

/** Lays the content out again, and with it the popup's window, each time [height] changes. */
private fun Modifier.measureAgainWhenChanged(height: Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        height.roundToPx()  // captured, so a new height is a new layout step
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
)

/** Put [text] in place of the selection (or at the cursor), with the cursor after it. */
internal fun typeInto(value: TextFieldValue, text: String): TextFieldValue {
    val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    return TextFieldValue(value.text.substring(0, start) + text + value.text.substring(end), TextRange(start + text.length))
}

/** Delete the selection, or the character before the cursor. */
internal fun deleteBack(value: TextFieldValue): TextFieldValue {
    val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    if (start != end) return TextFieldValue(value.text.substring(0, start) + value.text.substring(end), TextRange(start))
    if (start == 0) return value
    // A surrogate pair (emoji) goes as one
    val from = if (start >= 2 && Character.isSurrogatePair(value.text[start - 2], value.text[start - 1])) start - 2 else start - 1
    return TextFieldValue(value.text.substring(0, from) + value.text.substring(start), TextRange(from))
}

/** Keep a typed value within the field's limits: no new lines in a one-line field, at most [max] characters. */
internal fun fitTyped(value: TextFieldValue, max: Int, singleLine: Boolean): TextFieldValue {
    val text = (if (singleLine) value.text.replace('\n', ' ') else value.text).take(max)
    if (text == value.text) return value
    return TextFieldValue(text, TextRange(value.selection.start.coerceAtMost(text.length), value.selection.end.coerceAtMost(text.length)))
}

/** The next letter starts a sentence: nothing before the cursor, a new line, or a space after . ! or ? */
internal fun startsSentence(value: TextFieldValue): Boolean {
    val before = value.text.take(minOf(value.selection.start, value.selection.end).coerceAtLeast(0))
    val words = before.trimEnd(' ')
    if (words.isEmpty() || words.last() == '\n') return true
    return words.length < before.length && words.last() in ".!?"
}

/** The icon that opens and closes the panel (beside the Notes date button): the tablet's, when the app's is turned off. */
@Composable
internal fun KeyboardToggle(typing: CardTyping) {
    val own = GlobalAppSettings.current.appKeyboard
    val showing = if (own) typing.showing else typing.systemShowing
    val systemKeyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    Box(
        Modifier.size(EInkTheme.Global.touchTarget).noRippleClickable {
            when {
                own -> typing.toggle()
                showing -> systemKeyboard?.hide()
                else -> {
                    typing.target?.focus?.invoke()
                    scope.launch {
                        delay(100)  // after the field's input session has started
                        systemKeyboard?.show()
                    }
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (showing) Icons.Default.KeyboardHide else Icons.Default.Keyboard,
            contentDescription = if (showing) "Hide keyboard" else "Show keyboard",
            tint = EInkTheme.Colors.primary, modifier = Modifier.size(28.dp)
        )
    }
}

private val KEY_GAP = 4.dp
private const val DOUBLE_TAP_MS = 350L
private const val REPEAT_AFTER_MS = 400L
private const val REPEAT_EVERY_MS = 60L

/** The three rows between the digits and the space bar. Every keyboard row is ten key widths. */
internal val LETTER_ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
internal val SYMBOL_ROWS = listOf("@#$%&*()-_", "!?\":;/\\+=", "<>[]{}~€")

/** The height of one key: taller where the screen has the room (portrait). */
@Composable
private fun keyHeight(): Dp = if (LocalConfiguration.current.screenHeightDp >= 900) 56.dp else 46.dp

/** The panel at the bottom of the screen: the bar, and under it the keys or the writing area, which are equally tall. */
@Composable
internal fun DockedPanel(typing: CardTyping) {
    // In Pen only, fingers type on the keys as they do on the system keyboard. While writing they may only
    // use the bar: a hand rests on the rest
    val view = LocalView.current
    var panel by remember { mutableStateOf<RectF?>(null) }
    var bar by remember { mutableStateOf<RectF?>(null) }
    fun onScreen(b: Rect): RectF {
        val window = IntArray(2).also(view::getLocationOnScreen)
        return RectF(b.left + window[0], b.top + window[1], b.right + window[0], b.bottom + window[1])
    }
    val fingers = if (CardTyping.writes) bar else panel
    SideEffect { PenOnlyTouch.cardKeyboard = fingers }
    DisposableEffect(Unit) { onDispose { PenOnlyTouch.cardKeyboard = null } }
    Column(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { panel = onScreen(it.boundsInWindow()) }
            .background(EInkTheme.Colors.primary)  // black, so the white keys stand out
            .navigationBarsPadding()
    ) {
        PanelBar(typing, Modifier.onGloballyPositioned { bar = onScreen(it.boundsInWindow()) })
        if (CardTyping.writes) WritingArea(typing, keyHeight() * 5) else DockedKeyboard(typing)
    }
}

/**
 * The layout of a tablet's own keyboard: digits on top, the A row half a key in, Shift and Backspace
 * at the ends of the Z row, and a symbols page behind ?123. The digits, Backspace and the bottom row
 * stay in place on both pages.
 *
 * Shift: the first letter of a sentence is a capital by itself, one tap changes the next letter, and
 * two quick taps lock capitals.
 */
@Composable
internal fun DockedKeyboard(typing: CardTyping) {
    val target = typing.target
    var symbols by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var lastShift by remember { mutableStateOf(0L) }
    // Shift as tapped for the next letter; null leaves it to the sentence
    var tapped by remember(target) { mutableStateOf<Boolean?>(null) }
    val sentence by remember(target) { derivedStateOf { target?.let { startsSentence(it.read()) } == true } }
    val upper = locked || (tapped ?: sentence)

    val type: (String) -> Unit = { s ->
        typing.type { typeInto(it, s) }
        tapped = null
        lastShift = 0L  // Shift, a letter, Shift is not a double tap
    }
    val rows = if (symbols) SYMBOL_ROWS else LETTER_ROWS
    val keys: @Composable RowScope.(String, Float) -> Unit = { row, weight ->
        row.forEach { c ->
            val label = if (upper && !symbols) c.uppercase() else c.toString()
            TextKey(label, weight) { type(label) }
        }
    }

    Column(Modifier.padding(6.dp)) {
        KeyRow { "1234567890".forEach { c -> TextKey(c.toString()) { type(c.toString()) } } }
        KeyRow { keys(rows[0], 1f) }
        KeyRow {
            Spacer(Modifier.weight(0.5f))
            keys(rows[1], 1f)
            Spacer(Modifier.weight(0.5f))
        }
        KeyRow {
            if (!symbols) {
                IconKey(Icons.Default.KeyboardCapslock, if (locked) "Capitals locked" else "Shift", weight = 1.5f, selected = upper) {
                    val now = System.currentTimeMillis()
                    when {
                        locked -> { locked = false; tapped = false }
                        now - lastShift < DOUBLE_TAP_MS -> locked = true
                        else -> tapped = !upper
                    }
                    lastShift = now
                }
            }
            // With no Shift on the symbols page, its keys share that room
            keys(rows[2], if (symbols) 8.5f / rows[2].length else 1f)
            IconKey(Icons.AutoMirrored.Filled.Backspace, "Backspace", weight = 1.5f, repeats = true) {
                typing.type(::deleteBack)
                tapped = null
            }
        }
        KeyRow {
            TextKey(if (symbols) "ABC" else "?123", weight = 1.5f) { symbols = !symbols }
            IconKey(Icons.Default.Language, "Change to the system keyboard") { typing.changeToSystem() }
            TextKey(",") { type(",") }
            TextKey("space", weight = 3f) {
                type(" ")
                symbols = false  // back to the letters for the next word
            }
            TextKey("'") { type("'") }
            TextKey(".") { type(".") }
            IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", weight = 1.5f) { typing.enter() }
        }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun RowScope.TextKey(label: String, weight: Float = 1f, onPress: () -> Unit) {
    Key(weight, onPress = onPress) { dark ->
        Text(
            label, fontSize = EInkTheme.Typography.titleMedium, fontWeight = FontWeight.Medium,
            color = if (dark) EInkTheme.Colors.white else EInkTheme.Colors.primary, maxLines = 1
        )
    }
}

@Composable
private fun RowScope.IconKey(
    icon: ImageVector, label: String, weight: Float = 1f, selected: Boolean = false, repeats: Boolean = false, onPress: () -> Unit
) {
    Key(weight, selected, repeats, onPress) { dark ->
        Icon(icon, label, tint = if (dark) EInkTheme.Colors.white else EInkTheme.Colors.primary, modifier = Modifier.size(26.dp))
    }
}

/**
 * One key. It types as it is touched, not on release, so quick typing with two hands keeps its order;
 * it is black with a white outline while held. It takes no focus: the cursor stays where it is. The gap belongs to the key,
 * so a tap between two keys still types.
 */
@Composable
private fun RowScope.Key(
    weight: Float, selected: Boolean = false, repeats: Boolean = false, onPress: () -> Unit, content: @Composable (dark: Boolean) -> Unit
) {
    val press by rememberUpdatedState(onPress)
    var held by remember { mutableStateOf(false) }
    val dark = selected != held
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .weight(weight)
            .height(keyHeight())
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { press(); true }
            }
            .pointerInput(repeats) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    held = true
                    try {
                        press()
                        if (repeats) {
                            var wait = REPEAT_AFTER_MS
                            // Null after the wait: still held. The finger lifting or leaving ends it
                            while (withTimeoutOrNull(wait) { waitForUpOrCancellation(); true } == null) {
                                press()
                                wait = REPEAT_EVERY_MS
                            }
                        } else waitForUpOrCancellation()
                    } finally {
                        held = false
                    }
                }
            }
            .padding(KEY_GAP / 2)
            .background(if (dark) EInkTheme.Colors.primary else EInkTheme.ModernDialog.background, shape)
            // A dark key is as black as the keyboard behind it: its white outline keeps its shape
            .border(2.dp, EInkTheme.Colors.white, shape),
        contentAlignment = Alignment.Center
    ) { content(dark) }
}
