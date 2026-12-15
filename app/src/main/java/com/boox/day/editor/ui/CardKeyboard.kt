package com.boox.day.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest

/*
 * The task card's own keyboard (15 Dec 2026): a small QWERTY above Close / Delete / Move that types
 * at the cursor in the title or the notes, with no system keyboard covering half the screen. While
 * it is open the system keyboard stays shut; the text fields keep their cursor and selection.
 */

/** One text field the card keyboard can type into. */
internal class TypingTarget(
    /** Change the field's value (the field fits the result to its own limits). */
    val edit: ((TextFieldValue) -> TextFieldValue) -> Unit,
    /** Give the field the cursor, if it doesn't have it. */
    val focus: () -> Unit,
    /** The Enter key: a new line in the notes, Done in the title. */
    val enter: () -> Unit
)

@OptIn(ExperimentalComposeUiApi::class)
internal class CardTyping {
    var open by mutableStateOf(keyboardWasOpen)
        private set

    /** The field with the cursor, or the last one that had it. */
    var target: TypingTarget? = null
    /** Where keys go before any field has had the cursor: the notes. */
    var fallback: TypingTarget? = null

    fun toggle() {
        open = !open
        keyboardWasOpen = open
    }

    fun type(op: (TextFieldValue) -> TextFieldValue) {
        val t = target ?: fallback ?: return
        t.focus()
        t.edit(op)
    }

    fun enter() {
        val t = target ?: fallback ?: return
        t.focus()
        t.enter()
    }

    /** Holds every text input session back while [open], and lets it through again when closed. */

    val imeBlocker = object : PlatformTextInputInterceptor {
        override suspend fun interceptStartInputMethod(
            request: PlatformTextInputMethodRequest,
            nextHandler: PlatformTextInputSession
        ): Nothing {
            snapshotFlow { open }.collectLatest { blocked ->
                if (blocked) awaitCancellation() else nextHandler.startInputMethod(request)
            }
            awaitCancellation()
        }
    }

    private companion object {
        /** Open again on the next card if it was left open (until the app restarts). */
        var keyboardWasOpen = false
    }
}

internal val LocalCardTyping = staticCompositionLocalOf<CardTyping?> { null }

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

/** The button that opens and closes the card keyboard. */
@Composable
internal fun KeyboardToggle(typing: CardTyping) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
        Row(
            Modifier
                .height(EInkTheme.Global.touchTarget)
                .border(1.dp, EInkTheme.Colors.primary, RoundedCornerShape(EInkTheme.Global.cornerRadius))
                .noRippleClickable { typing.toggle() }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (typing.open) Icons.Default.KeyboardHide else Icons.Default.Keyboard,
                contentDescription = null, tint = EInkTheme.Colors.primary, modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (typing.open) "Hide Keyboard" else "Keyboard",
                fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary
            )
        }
    }
}

private val KEY_HEIGHT = 44.dp
private val KEY_GAP = 4.dp

/** Five rows of ten: digits, QWERTY with Backspace and Shift, then punctuation, Space and Enter. */
@Composable
internal fun CompactKeyboard(typing: CardTyping) {
    var shift by remember { mutableStateOf(false) }
    val letter: (Char) -> Unit = { c ->
        val s = if (shift) c.uppercaseChar().toString() else c.toString()
        typing.type { typeInto(it, s) }
        shift = false
    }
    val plain: (String) -> Unit = { s -> typing.type { typeInto(it, s) } }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(KEY_GAP)
    ) {
        KeyRow { "1234567890".forEach { c -> TextKey(c.toString()) { plain(c.toString()) } } }
        KeyRow { "qwertyuiop".forEach { c -> TextKey(if (shift) c.uppercase() else c.toString()) { letter(c) } } }
        KeyRow {
            "asdfghjkl".forEach { c -> TextKey(if (shift) c.uppercase() else c.toString()) { letter(c) } }
            Key(onClick = { typing.type(::deleteBack) }) {
                Icon(Icons.AutoMirrored.Filled.Backspace, "Backspace", tint = EInkTheme.Colors.primary, modifier = Modifier.size(24.dp))
            }
        }
        KeyRow {
            Key(selected = shift, onClick = { shift = !shift }) {
                Icon(
                    Icons.Default.KeyboardCapslock, "Shift",
                    tint = if (shift) EInkTheme.Colors.white else EInkTheme.Colors.primary, modifier = Modifier.size(24.dp)
                )
            }
            "zxcvbnm".forEach { c -> TextKey(if (shift) c.uppercase() else c.toString()) { letter(c) } }
            TextKey(",") { plain(",") }
            TextKey(".") { plain(".") }
        }
        KeyRow {
            TextKey("-") { plain("-") }
            TextKey("'") { plain("'") }
            TextKey("space", weight = 4f) { plain(" ") }
            TextKey("?") { plain("?") }
            TextKey(":") { plain(":") }
            Key(weight = 2f, onClick = { typing.enter() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", tint = EInkTheme.Colors.primary, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KEY_GAP), content = content)
}

@Composable
private fun RowScope.TextKey(label: String, weight: Float = 1f, onClick: () -> Unit) {
    Key(weight = weight, onClick = onClick) {
        Text(label, fontSize = EInkTheme.Typography.bodyLarge, fontWeight = FontWeight.Medium, color = EInkTheme.Colors.primary, maxLines = 1)
    }
}

@Composable
private fun RowScope.Key(weight: Float = 1f, selected: Boolean = false, onClick: () -> Unit, content: @Composable () -> Unit) {
    // No ripple and no focus: tapping a key leaves the cursor where it is
    Box(
        Modifier
            .weight(weight)
            .height(KEY_HEIGHT)
            .background(if (selected) EInkTheme.Colors.primary else EInkTheme.ModernDialog.background, RoundedCornerShape(6.dp))
            .border(1.dp, EInkTheme.Colors.primary, RoundedCornerShape(6.dp))
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}
