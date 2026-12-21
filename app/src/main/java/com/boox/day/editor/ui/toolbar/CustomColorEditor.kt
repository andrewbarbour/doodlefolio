package com.boox.day.editor.ui.toolbar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boox.day.editor.tools.HexColor
import com.boox.day.editor.tools.HsvColor
import com.boox.day.ui.noRippleClickable
import kotlin.math.roundToInt

/**
 * The custom colour editor (Dec 2026, colour picker redesign stage 7), shown in the colour picker's
 * place. Starts on [initialColor], the tool's colour. A saturation and brightness area, a hue slider
 * and a hex field change one proposed colour, each following the others. The area and the slider
 * follow a finger or stylus from the first touch, not only a drag, and their handles are large.
 *
 * Cancel and Apply sit at the top, clear of the on-screen keyboard. Apply gives [onApply] the
 * proposed colour, opaque (the tool keeps its own opacity); it is off while the hex field holds no
 * valid colour. Cancel changes nothing. [title], [subtitle]: what is being edited (a one-off colour,
 * or a colour of the tool's own palette, stage 8).
 * [initialText]: for tests, the hex field's text to start with.
 */
@Composable
fun CustomColorEditor(
    initialColor: Int,
    toolName: String,
    onApply: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    initialText: String? = null,
    title: String = "Custom colour",
    subtitle: String = "$toolName colour",
) {
    val start = remember { initialColor or (0xFF shl 24) }
    var hsv by remember { mutableStateOf(HsvColor.of(initialText?.let(HexColor::parse) ?: start)) }
    var hex by remember { mutableStateOf(initialText ?: HexColor.format(start)) }
    val proposed = HexColor.parse(hex)
    val focus = LocalFocusManager.current

    // The area and the slider set the colour; the hex field then shows it
    val setHsv: (HsvColor) -> Unit = {
        hsv = it
        hex = HexColor.format(it.toArgb())
        focus.clearFocus()
    }
    // A typed colour moves the area and the slider; a grey keeps the hue it had
    val setHex: (String) -> Unit = { text ->
        hex = HexColor.clean(text)
        HexColor.parse(hex)?.let { hsv = HsvColor.of(it, keepHue = hsv.hue, keepSaturation = hsv.saturation) }
    }

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .width(PANEL_WIDTH)
            .background(Color.White, shape)
            .border(1.dp, EDITOR_BORDER, shape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        // Cancel · title · Apply
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.height(48.dp).semantics { role = Role.Button }.noRippleClickable(onClick = onCancel),
                contentAlignment = Alignment.CenterStart
            ) { Text("Cancel", fontSize = 15.sp, color = EDITOR_INK) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = EDITOR_INK,
                    modifier = Modifier.semantics { heading() })
                Text(subtitle, fontSize = 12.sp, color = EDITOR_MUTED, maxLines = 1)
            }
            val enabled = proposed != null
            Box(
                Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (enabled) EDITOR_INK else DISABLED)
                    .semantics { role = Role.Button; if (!enabled) disabled() }
                    .noRippleClickable { proposed?.let(onApply) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) { Text("Apply", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
        }

        // Current and new, side by side; the hex code
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
            Column {
                Row(Modifier.size(PREVIEW_WIDTH, 44.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, EDITOR_BORDER, RoundedCornerShape(8.dp))) {
                    Box(Modifier.weight(1f).height(44.dp).background(Color(start))
                        .semantics { contentDescription = "Current colour ${HexColor.format(start)}" })
                    Box(Modifier.weight(1f).height(44.dp).background(Color(proposed ?: hsv.toArgb()))
                        .semantics { contentDescription = "New colour ${proposed?.let(HexColor::format) ?: "not valid"}" })
                }
                Row(Modifier.width(PREVIEW_WIDTH)) {
                    Text("Current", fontSize = 11.sp, color = EDITOR_MUTED, modifier = Modifier.weight(1f).padding(top = 2.dp))
                    Text("New", fontSize = 11.sp, color = EDITOR_MUTED, modifier = Modifier.weight(1f).padding(top = 2.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicTextField(
                    value = hex,
                    onValueChange = setHex,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 18.sp, fontFamily = FontFamily.Monospace, color = EDITOR_INK),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .border(if (proposed == null) 2.dp else 1.dp, if (proposed == null) ERROR else EDITOR_BORDER, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .semantics { contentDescription = "Hex colour code" },
                )
                Text(
                    if (proposed == null) "Six hex digits, like #2459C4" else "Hex code",
                    fontSize = 11.sp,
                    color = if (proposed == null) ERROR else EDITOR_MUTED,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        // Saturation (across) and brightness (down) for the hue
        Canvas(
            Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .height(AREA_HEIGHT)
                .semantics {
                    contentDescription = "Saturation and brightness"
                    stateDescription = "Saturation ${(hsv.saturation * 100).roundToInt()}%, brightness ${(hsv.value * 100).roundToInt()}%"
                }
                .pointerInput(Unit) {
                    followTouch { x, y ->
                        val (s, v) = saturationValueAt(x, y, size.width.toFloat(), size.height.toFloat())
                        setHsv(hsv.copy(saturation = s, value = v))
                    }
                }
        ) {
            val radius = CornerRadius(8.dp.toPx())
            drawRoundRect(Color(HsvColor(hsv.hue, 1f, 1f).toArgb()), cornerRadius = radius)
            drawRoundRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))), cornerRadius = radius)
            drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)), cornerRadius = radius)
            drawRoundRect(EDITOR_BORDER, cornerRadius = radius, style = Stroke(1.dp.toPx()))
            handle(Offset(hsv.saturation * size.width, (1 - hsv.value) * size.height), Color(hsv.toArgb()))
        }

        // Hue
        Canvas(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(HUE_TARGET)
                .semantics {
                    contentDescription = "Hue"
                    stateDescription = "${hsv.hue.roundToInt()} degrees"
                }
                .pointerInput(Unit) {
                    followTouch { x, _ ->
                        val hue = hueAt(x, size.width.toFloat(), HUE_TARGET.toPx() / 2)
                        // A grey has no hue to show: give it full colour so the change can be seen
                        val s = if (hsv.saturation == 0f) 1f else hsv.saturation
                        val v = if (hsv.value == 0f) 1f else hsv.value
                        setHsv(HsvColor(hue, s, v))
                    }
                }
        ) {
            val inset = size.height / 2
            val track = 18.dp.toPx()
            val top = (size.height - track) / 2
            drawRoundRect(
                Brush.horizontalGradient(HUES, startX = inset, endX = size.width - inset),
                topLeft = Offset(0f, top), size = Size(size.width, track), cornerRadius = CornerRadius(track / 2)
            )
            val x = inset + hsv.hue / 360f * (size.width - 2 * inset)
            handle(Offset(x, size.height / 2), Color(HsvColor(hsv.hue, 1f, 1f).toArgb()))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Saturation and brightness at ([x], [y]) in an area [width] by [height]: left grey, right full; top bright, bottom black. */
internal fun saturationValueAt(x: Float, y: Float, width: Float, height: Float): Pair<Float, Float> =
    (x / width).coerceIn(0f, 1f) to (1f - y / height).coerceIn(0f, 1f)

/** The hue at [x] on a slider [width] wide whose ends are [inset] in (the handle's radius), so 0 and 360 are reachable. */
internal fun hueAt(x: Float, width: Float, inset: Float): Float =
    ((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f) * 360f

/**
 * Calls [onMove] with each position of the finger or stylus that touches here, from the touch
 * itself to the lift, then [onEnd]; and keeps the gesture from anything under it.
 */
internal suspend fun PointerInputScope.followTouch(onEnd: () -> Unit = {}, onMove: (Float, Float) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        onMove(down.position.x, down.position.y)
        val id = down.id
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == id } ?: break
            if (!change.pressed) break
            change.consume()
            onMove(change.position.x, change.position.y)
        }
        onEnd()
    }
}

/** A handle: the colour, in a white ring with a dark edge, so it shows on any colour. */
private fun DrawScope.handle(at: Offset, color: Color) {
    val r = HANDLE_RADIUS.toPx()
    drawCircle(Color.Black.copy(alpha = 0.55f), r + 1.5.dp.toPx(), at)
    drawCircle(Color.White, r, at)
    drawCircle(color, r - 3.dp.toPx(), at)
}

private val HUES = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color(HsvColor(it, 1f, 1f).toArgb()) }
private val AREA_HEIGHT = 170.dp
/** The hue slider's touch height: a full stylus or finger target. */
private val HUE_TARGET = 44.dp
private val HANDLE_RADIUS = 13.dp
private val PREVIEW_WIDTH = 120.dp
private val EDITOR_INK = Color(0xFF202124)
private val EDITOR_MUTED = Color(0xFF6B6B6B)
private val EDITOR_BORDER = Color(0xFFBDBDBD)
private val DISABLED = Color(0xFFB0B0B0)
private val ERROR = Color(0xFFB3261E)
