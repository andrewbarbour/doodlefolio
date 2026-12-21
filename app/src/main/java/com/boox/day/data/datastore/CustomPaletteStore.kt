package com.boox.day.data.datastore

import android.content.Context
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.ColorPalette
import com.boox.day.editor.tools.HexColor
import com.boox.day.editor.tools.PaletteEdits
import com.boox.day.editor.utils.Pen

/**
 * Where each tool's palette edits are kept (Dec 2026, colour picker redesign stage 8): on this
 * tablet, apart from the pen settings (SharedPreferences "palette_edits", one entry per tool and
 * palette). The tool's settings save only which palette it uses.
 */
object CustomPaletteStore {
    private const val PREFS = "palette_edits"

    /** [pen]'s edited palettes, by palette id; a palette it never edited is not in it. */
    fun editsFor(context: Context, pen: Pen): Map<String, ColorPalette> {
        val prefs = prefs(context)
        return BuiltInPalettes.all.mapNotNull { original ->
            PaletteEdits.decode(original, prefs.getString(key(pen, original.id), null))?.takeIf { it.edited }
        }.associateBy { it.id }
    }

    /** Keeps [palette] as [pen]'s edit of it; one back to its original colours is no edit. */
    fun save(context: Context, pen: Pen, palette: ColorPalette) {
        val edit = prefs(context).edit()
        if (palette.edited) edit.putString(key(pen, palette.id), PaletteEdits.encode(palette))
        else edit.remove(key(pen, palette.id))
        edit.apply()
    }

    /** [pen]'s edits of [paletteId] gone: the original colours again. */
    fun reset(context: Context, pen: Pen, paletteId: String) {
        prefs(context).edit().remove(key(pen, paletteId)).apply()
    }

    /**
     * The "My Pen" palettes test build 1.1.8-45 made (SharedPreferences "custom_palettes", key
     * "custom_<tool>", "<palette name>;<colours>") become edits of the palette each was made from,
     * unless the tool has edited that one since. Returns that palette's id, or null if there was none.
     */
    fun carryOverOwnPalette(context: Context, pen: Pen): String? {
        val old = context.applicationContext.getSharedPreferences("custom_palettes", Context.MODE_PRIVATE)
        val oldKey = "custom_" + PaletteEdits.toolKey(pen)
        val text = old.getString(oldKey, null) ?: return null
        old.edit().remove(oldKey).apply()
        val parts = text.split(";", limit = 2)
        val original = BuiltInPalettes.all.firstOrNull { it.name == parts.firstOrNull() } ?: return null
        val colors = parts.getOrNull(1)?.split(",")?.map { HexColor.parse(it) ?: return null } ?: return null
        if (prefs(context).contains(key(pen, original.id)) || colors.size != ColorPalette.SIZE) return original.id
        save(context, pen, PaletteEdits.edited(original, colors))
        return original.id
    }

    private fun key(pen: Pen, paletteId: String) = PaletteEdits.toolKey(pen) + "/" + paletteId

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
