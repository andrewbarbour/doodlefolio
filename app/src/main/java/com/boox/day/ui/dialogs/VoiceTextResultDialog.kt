package com.boox.day.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.boox.day.ui.noRippleClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.boox.day.editor.ui.KeyboardToggle
import com.boox.day.editor.ui.TypingPopup
import com.boox.day.editor.ui.TypingTarget
import com.boox.day.editor.ui.rememberCardTyping
import com.boox.day.editor.ui.typeInto
import com.boox.day.editor.ui.typingField
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boox.day.ui.theme.EInkTheme

/**
 * Actions that can be taken with voice-transcribed text.
 * Similar to RecognitionAction but without stroke-related options.
 */
sealed class VoiceTextAction {
    data class CopyToClipboard(val text: String) : VoiceTextAction()
    data class PlaceOnCurrentPage(val text: String) : VoiceTextAction()
    data class PlaceOnNewPage(val text: String) : VoiceTextAction()
}

/**
 * Dialog for showing voice transcription results with action options.
 * Allows user to edit the text and choose where to place it.
 * Optimized for e-ink display with black/white theme.
 */
@Composable
fun VoiceTextResultDialog(
    transcribedText: String,
    onAction: (VoiceTextAction) -> Unit,
    onDismiss: () -> Unit
) {
    var field by remember { mutableStateOf(TextFieldValue(transcribedText, TextRange(transcribedText.length))) }
    val editedText = field.text
    // The app's keyboard (18 Dec 2026), opened and closed by the icon beside the title
    val focus = remember { FocusRequester() }
    val typing = rememberCardTyping()
    val target = remember {
        TypingTarget(
            read = { field },
            edit = { op -> field = op(field) },
            focus = { runCatching { focus.requestFocus() } },
            enter = { field = typeInto(field, "\n") }
        )
    }
    val touches = typingField(typing, target, isFallback = true)

    // E-Ink: a Popup instead of a Dialog, to avoid the system scrim. The card sits in the space above
    // the keyboard, so its actions stay visible (it scrolls if a small screen can't fit it)
    TypingPopup(typing, onClose = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth(EInkTheme.ModernDialog.widthFraction)
                .background(EInkTheme.ModernDialog.background, RoundedCornerShape(EInkTheme.ModernDialog.cornerRadius))
                .border(EInkTheme.ModernDialog.borderWidth, EInkTheme.ModernDialog.borderColor, RoundedCornerShape(EInkTheme.ModernDialog.cornerRadius))
                .noRippleClickable { }  // taps inside don't close
                .verticalScroll(rememberScrollState())
                .padding(EInkTheme.ModernDialog.padding)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Voice Transcription",
                    fontSize = EInkTheme.ModernDialog.titleFontSize,
                    fontWeight = FontWeight.Bold,
                    color = EInkTheme.ModernDialog.titleColor
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KeyboardToggle(typing)
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, "Close", modifier = Modifier.size(20.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Editable text field
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 150.dp)
                    .focusRequester(focus)
                    .onFocusChanged { if (it.isFocused) typing.cursorIn(target) },
                interactionSource = touches,
                label = { Text("Transcribed Text") },
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    focusedBorderColor = EInkTheme.Colors.primary,
                    unfocusedBorderColor = EInkTheme.Colors.primary,
                    cursorColor = EInkTheme.Colors.primary,
                    focusedLabelColor = EInkTheme.Colors.primary
                )
            )

            Spacer(Modifier.height(16.dp))

            // Action buttons
            Text("What would you like to do?", fontSize = EInkTheme.Typography.bodySmall, color = EInkTheme.Colors.gray)
            Spacer(Modifier.height(8.dp))

            // Copy to clipboard
            VoiceActionRow(
                icon = Icons.Default.ContentCopy,
                text = "Copy to clipboard",
                onClick = {
                    onAction(VoiceTextAction.CopyToClipboard(editedText))
                }
            )

            // Place on current page
            VoiceActionRow(
                icon = Icons.Default.NoteAdd,
                text = "Place on current page",
                onClick = {
                    onAction(VoiceTextAction.PlaceOnCurrentPage(editedText))
                }
            )

            // Place on new page
            VoiceActionRow(
                icon = Icons.Default.PostAdd,
                text = "Place on new page",
                onClick = {
                    onAction(VoiceTextAction.PlaceOnNewPage(editedText))
                }
            )
        }
    }
}

/**
 * Action row for voice text results.
 * Shows icon + text in a clickable card.
 */
@Composable
private fun VoiceActionRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .noRippleClickable(onClick = onClick),
        backgroundColor = EInkTheme.Colors.white,
        elevation = 0.dp,
        border = BorderStroke(EInkTheme.Global.borderWidth, EInkTheme.Colors.primary),
        shape = RoundedCornerShape(EInkTheme.Global.cornerRadius)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = EInkTheme.Colors.primary
            )
            Spacer(Modifier.width(12.dp))
            Text(text, fontSize = EInkTheme.Typography.bodyMedium)
        }
    }
}
