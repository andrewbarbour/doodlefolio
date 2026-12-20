package com.boox.day.booxnotes

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat

/**
 * Can BooxDay read the Boox Notes folder? (Oct 2026: one check instead of copies.) Android 11 and
 * later need "All files access". Android 10 (requestLegacyExternalStorage is set) needs the storage
 * permission: the copies said yes there, while the scan required it and nothing asked for it, so
 * Boox Notes never scanned on Android 10 tablets.
 */
object BooxNotesAccess {
    /** The runtime permissions Android 10 asks for. */
    val LEGACY_PERMISSIONS = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    val usesRuntimePermission: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /**
     * BOOX tablet, so BOOX's Notes app may be here (Dec 2026). Elsewhere Boox Notes has nothing to read: the
     * Settings row opens Handwriting Search only, and the toolbar has no B button. [overrideForTests] stands in.
     */
    val onThisTablet: Boolean get() = overrideForTests ?: detected
    private val detected: Boolean by lazy { com.boox.day.notifications.NotificationPermissionHelper.isBooxDevice() }
    @Volatile internal var overrideForTests: Boolean? = null

    /** The Settings row and its window: both pages on BOOX, Handwriting Search alone elsewhere */
    val settingsName: String get() = if (onThisTablet) "Boox Notes & Search" else "Handwriting Search"

    /** Where Read my handwriting is, for Help, tips and AI Settings */
    val handwritingSearchPath: String
        get() = if (onThisTablet) "Settings → Boox Notes & Search → Handwriting Search" else "Settings → Handwriting Search"

    fun has(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            LEGACY_PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        }
}
