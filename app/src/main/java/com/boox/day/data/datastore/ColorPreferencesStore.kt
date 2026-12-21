package com.boox.day.data.datastore

import android.content.Context
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.ColorPalette

/**
 * The colour picker's own preferences (Dec 2026, colour picker redesign stage 5), apart from the
 * pen settings: for now the palette last chosen. Kept on this tablet (SharedPreferences
 * "color_preferences"); favourites, recent colours and user palettes will join it.
 */
object ColorPreferencesStore {
    private const val PREFS = "color_preferences"
    private const val KEY_PALETTE = "palette_id"

    /** The palette last chosen; Everyday before any choice, or when its id is unknown. */
    fun palette(context: Context): ColorPalette =
        BuiltInPalettes.byId(prefs(context).getString(KEY_PALETTE, null))

    fun setPalette(context: Context, palette: ColorPalette) {
        prefs(context).edit().putString(KEY_PALETTE, palette.id).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
