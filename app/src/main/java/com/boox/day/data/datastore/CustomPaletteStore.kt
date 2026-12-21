package com.boox.day.data.datastore

import android.content.Context
import com.boox.day.editor.tools.ColorPalette
import com.boox.day.editor.tools.CustomPalettes
import com.boox.day.editor.utils.Pen

/**
 * Where each tool's own palette is kept (Dec 2026, colour picker redesign stage 8): on this tablet,
 * apart from the pen settings (SharedPreferences "custom_palettes", one entry per tool). The tool's
 * settings save only which palette it uses.
 */
object CustomPaletteStore {
    private const val PREFS = "custom_palettes"

    /** [pen]'s own palette; null if it has none (or what was saved is damaged). */
    fun load(context: Context, pen: Pen): ColorPalette? =
        CustomPalettes.decode(pen, prefs(context).getString(CustomPalettes.idFor(pen), null))

    fun save(context: Context, pen: Pen, palette: ColorPalette) {
        prefs(context).edit().putString(CustomPalettes.idFor(pen), CustomPalettes.encode(palette)).apply()
    }

    fun delete(context: Context, pen: Pen) {
        prefs(context).edit().remove(CustomPalettes.idFor(pen)).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
