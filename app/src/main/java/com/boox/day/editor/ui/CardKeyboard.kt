package com.boox.day.editor.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.RectF
import android.os.Build
import android.view.inputmethod.InputMethodManager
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.ui.ScreenTopLeft
import com.boox.day.ui.components.keyboardHeight
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/*
 * The app's own keyboard (15 Dec 2026; full width at the bottom of the screen since 28 Dec 2026). It
 * types at the cursor in the task card, the voice transcript and the document cards, and opens when
 * one of their fields is tapped. The system keyboard stays shut meanwhile. The globe key
 * changes to the system keyboard (other languages, swipe, suggestions) until the keyboard icon on
 * the card brings this one back. The preference "DoodleFolio keyboard" turns this one off altogether.
 *
 * The pen writes in the fields instead (Android's own handwriting, 28 Dec 2026): touching a field with
 * it opens no keyboard.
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
    val enter: () -> Unit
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

    /** The pen touched the card last, not a finger, and what it writes can become text. */
    var penWrites = false
        private set

    /** The pen may be writing: Android's handwriting needs the field's text input session. */
    private var penWriting by mutableStateOf(false)

    /** The keyboard is on screen. */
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
            penWriting = false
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
        penWriting = false
    }

    /**
     * The card was touched, by the pen ([pen]) or a finger. Android also takes writing that starts a little
     * outside a field, so the pen counts anywhere on the card. An open keyboard stays, so the field doesn't
     * move under the pen.
     */
    fun touched(pen: Boolean, context: Context) {
        penWrites = pen && canWrite(context)
        if (penWrites) penWriting = true
    }

    /** The keyboard icon on the card, while the app's keyboard is turned on. */
    fun toggle() {
        if (showing) {
            open = false
        } else {
            useSystem = false
            open = true
            penWriting = false
        }
    }

    /** The globe key. */
    fun changeToSystem() {
        target?.focus?.invoke()
        useSystem = true
    }

    fun type(op: (TextFieldValue) -> TextFieldValue) {
        val t = target ?: return
        t.focus()
        t.edit(op)
    }

    fun enter() {
        val t = target ?: return
        t.focus()
        t.enter()
    }

    /** Holds the text input sessions of a card with [fields] back, unless the system keyboard was chosen or the pen writes. */
    val imeBlocker = object : PlatformTextInputInterceptor {
        override suspend fun interceptStartInputMethod(
            request: PlatformTextInputMethodRequest,
            nextHandler: PlatformTextInputSession
        ): Nothing {
            snapshotFlow { !useSystem && !penWriting && fields.isNotEmpty() }.collectLatest { blocked ->
                if (blocked) awaitCancellation() else nextHandler.startInputMethod(request)
            }
            awaitCancellation()
        }
    }

    companion object {
        private const val KEY = "use_system_keyboard"
        private var prefs: SharedPreferences? = null
        private var systemChosen by mutableStateOf(false)

        /** The system keyboard types: the app's is turned off, or the globe key chose it (kept when the app restarts). */
        var useSystem: Boolean
            get() = systemChosen || !GlobalAppSettings.current.appKeyboard
            private set(value) {
                systemChosen = value
                prefs?.edit()?.putBoolean(KEY, value)?.apply()
            }

        /** Android can turn pen writing in a text field into text: it is on in the tablet's settings and the system keyboard does it. */
        var canWrite: (Context) -> Boolean = { context ->
            Build.VERSION.SDK_INT >= 34 && runCatching {
                context.getSystemService(InputMethodManager::class.java).isStylusHandwritingAvailable
            }.getOrDefault(false)
        }

        /** The app's keyboard was turned on: an earlier globe key no longer counts. */
        fun bringBack(context: Context) {
            load(context)
            useSystem = false
        }

        fun load(context: Context) {
            if (prefs != null) return
            prefs = context.applicationContext.getSharedPreferences("card_keyboard", Context.MODE_PRIVATE)
                .also { systemChosen = it.getBoolean(KEY, false) }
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
 * interaction source: a finger in the field opens the keyboard, the pen writes. */
@Composable
internal fun typingField(typing: CardTyping?, target: TypingTarget, isFallback: Boolean = false): MutableInteractionSource {
    val touches = remember { MutableInteractionSource() }
    if (typing != null) {
        DisposableEffect(typing, target) {
            typing.add(target, isFallback)
            onDispose { typing.remove(target) }
        }
        LaunchedEffect(typing, target) {
            touches.interactions.collect { if (it is PressInteraction.Press && !typing.penWrites) typing.openFor(target) }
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
    val context = LocalContext.current
    SideEffect { typing.systemShowing = screenKeyboard > 0.dp }
    Popup(
        popupPositionProvider = ScreenTopLeft,
        onDismissRequest = onBack,  // the content fills the window, so this is the Back key only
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
        // Writing with the pen starts a text input session, and the field then asks for the system keyboard
        val onlyWhenChosen = remember(systemKeyboard) {
            object : SoftwareKeyboardController {
                override fun show() { if (CardTyping.useSystem) systemKeyboard?.show() }
                override fun hide() { systemKeyboard?.hide() }
            }
        }
        CompositionLocalProvider(LocalCardTyping provides typing, LocalSoftwareKeyboardController provides onlyWhenChosen) {
            InterceptPlatformTextInput(typing.imeBlocker) {
                Column(
                    Modifier.noteWhoTouches(typing, context).measureAgainWhenChanged(screenKeyboard).fillMaxSize().padding(bottom = keyboardHeight())
                ) {
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().noRippleClickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                        content = content
                    )
                    if (typing.showing) DockedKeyboard(typing)
                }
            }
        }
    }
}

/** Sees each touch before the fields do, and takes none. The keyboard's own touches don't count. */
private fun Modifier.noteWhoTouches(typing: CardTyping, context: Context): Modifier = pointerInput(typing, context) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // The window covers the screen, so a place in it is a place on the screen
        if (PenOnlyTouch.cardKeyboard?.contains(down.position.x, down.position.y) == true) return@awaitEachGesture
        typing.touched(down.type == PointerType.Stylus || down.type == PointerType.Eraser, context)
    }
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

/** The icon that opens and closes the keyboard (beside the Notes date button): the tablet's, when the app's is turned off. */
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

    // Fingers type here even in Pen only, as they do on the system keyboard
    val view = LocalView.current
    DisposableEffect(Unit) { onDispose { PenOnlyTouch.cardKeyboard = null } }
    Column(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { at ->
                val window = IntArray(2).also(view::getLocationOnScreen)
                val b = at.boundsInWindow()
                PenOnlyTouch.cardKeyboard = RectF(b.left + window[0], b.top + window[1], b.right + window[0], b.bottom + window[1])
            }
            .background(EInkTheme.Colors.primary)  // black, so the white keys stand out
            .navigationBarsPadding()
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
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
    // Taller keys where the screen has the room (portrait)
    val height = if (LocalConfiguration.current.screenHeightDp >= 900) 56.dp else 46.dp
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .weight(weight)
            .height(height)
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
