package com.boox.day.editor.tools

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A colour as hue (0 to 360), saturation and brightness (0 to 1), as the custom colour editor
 * shows it (Dec 2026, colour picker redesign stage 7). Always opaque: a tool's opacity is kept
 * apart from its colour (PenSetting.opacity).
 */
data class HsvColor(val hue: Float, val saturation: Float, val value: Float) {

    /** The opaque ARGB colour. */
    fun toArgb(): Int {
        val h = ((hue % 360f) + 360f) % 360f / 60f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1 - abs(h % 2 - 1))
        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = v - c
        fun byte(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    companion object {
        /**
         * [argb] (its alpha ignored) as hue, saturation and brightness. A grey has no hue of its own,
         * and black no saturation either: they keep [keepHue] and [keepSaturation], so the hue slider
         * and the area don't jump when a grey is typed in.
         */
        fun of(argb: Int, keepHue: Float = 0f, keepSaturation: Float = 0f): HsvColor {
            val r = (argb shr 16 and 0xFF) / 255f
            val g = (argb shr 8 and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val d = max - min
            if (max == 0f) return HsvColor(keepHue, keepSaturation, 0f)
            if (d == 0f) return HsvColor(keepHue, 0f, max)
            val hue = when (max) {
                r -> 60f * (((g - b) / d) % 6f)
                g -> 60f * ((b - r) / d + 2f)
                else -> 60f * ((r - g) / d + 4f)
            }
            return HsvColor((hue + 360f) % 360f, d / max, max)
        }
    }
}

/** Hexadecimal colour codes, as typed in the custom colour editor. */
object HexColor {
    /** Longest text the field takes: "#" and six digits. */
    const val MAX_LENGTH = 7

    /**
     * The opaque colour [text] names: six hex digits ("#2459C4" or "2459c4"), or three, each doubled
     * ("#25C" = "#2255CC"); spaces around it are ignored. Anything else, null: it can't be applied.
     */
    fun parse(text: String): Int? {
        val digits = text.trim().removePrefix("#")
        if (digits.any { it !in HEX_DIGITS }) return null
        val six = when (digits.length) {
            6 -> digits
            3 -> digits.map { "$it$it" }.joinToString("")
            else -> return null
        }
        return (0xFF shl 24) or six.toInt(16)
    }

    /** "#RRGGBB", upper case; the alpha is left out. */
    fun format(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    /** What the field keeps of typed [text]: hex digits and a leading "#", upper case, [MAX_LENGTH] at most. */
    fun clean(text: String): String {
        val upper = text.uppercase().filter { it in HEX_DIGITS || it == '#' }
        val hash = if (upper.startsWith("#")) "#" else ""
        return (hash + upper.replace("#", "")).take(MAX_LENGTH)
    }

    private const val HEX_DIGITS = "0123456789abcdefABCDEF"
}
