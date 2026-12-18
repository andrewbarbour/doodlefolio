package com.boox.day.io

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.boox.day.TAG
import com.boox.day.diagnostics.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException


/**
 * Shares a lasso selection as a PNG (Dec 2026): a transparent background, so only the ink, pictures
 * and text boxes go into the other app.
 */
fun shareBitmap(context: Context, bitmap: Bitmap) {
    val contentUri = saveBitmapToCache(context, bitmap, "selection.png") ?: return
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, contentUri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("", contentUri)
    val chooser = Intent.createChooser(send, "Share")
    if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}


// move to SelectionState?
fun copyBitmapToClipboard(context: Context, bitmap: Bitmap) {
    // Save bitmap to cache and get a URI
    val uri = saveBitmapToCache(context, bitmap) ?: return

    // Grant temporary permission to read the URI
    context.grantUriPermission(
        context.packageName,
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    )

    // Create a ClipData holding the URI
    val clipData = ClipData.newUri(context.contentResolver, "Image", uri)

    // Set the ClipData to the clipboard
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(clipData)
}

/** Saves [bitmap] as a PNG as it is: what isn't drawn stays transparent (Dec 2026; it used to be filled white). */
private fun saveBitmapToCache(context: Context, bitmap: Bitmap, name: String = "share.png"): Uri? {
    val bmpWithBackground = bitmap

    val cachePath = File(context.cacheDir, "images")
    Log.i(TAG, cachePath.toString())
    cachePath.mkdirs()
    try {
        val stream =
            FileOutputStream(File(cachePath, name))
        bmpWithBackground.compress(
            Bitmap.CompressFormat.PNG,
            100,
            stream
        )
        stream.close()
    } catch (e: IOException) {
        e.printStackTrace()
        return null
    }

    val bitmapFile = File(cachePath, name)
    return FileProvider.getUriForFile(
        context,
        "com.boox.day.provider", //(use your app signature + ".provider" )
        bitmapFile
    )
}
