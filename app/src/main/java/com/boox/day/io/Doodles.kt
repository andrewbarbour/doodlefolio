package com.boox.day.io

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.boox.day.devicesync.transport.DriveFolderRoles
import com.boox.day.diagnostics.Log
import com.boox.day.sync.GoogleAuthManager
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import com.google.api.services.drive.model.File as DriveFile

/**
 * "Save Doodle" (Dec 2026, owner): the lasso selection as a PNG with a transparent background, kept
 * on the tablet in Pictures/DoodleFolio/Doodles/ (Files, Gallery; no permission needed) and, when a
 * Google account is connected for backup, copied to "DoodleFolio/Doodles" in its Google Drive. The
 * upload waits for a connection and is tried again if it fails. The Drive folders are new and
 * separate from BooxDay/ (backup and sync), which they never touch.
 */
object Doodles {
    const val LOCAL_FOLDER = "Pictures/DoodleFolio/Doodles/"
    const val DRIVE_ROOT_NAME = "DoodleFolio"
    const val DRIVE_FOLDER_NAME = "Doodles"
    internal const val ROLE_DRIVE_ROOT = "doodleFolioRoot"
    internal const val ROLE_DRIVE_DOODLES = "doodles"
    internal const val ROLE_DRIVE_REVIEWED = "reviewed"

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")

    /** "Doodle 2026-12-21 15.04.09.png": sorts by date, and safe on every file system and in Drive. */
    fun fileName(time: LocalDateTime): String = "Doodle ${time.format(STAMP)}.png"

    sealed class Saved {
        /** Saved on the tablet; [uploading]: queued for Google Drive too. */
        data class Done(val name: String, val uploading: Boolean) : Saved()
        object Failed : Saved()
    }

    /** Saves [bitmap] and queues its upload. */
    suspend fun save(context: Context, bitmap: Bitmap, time: LocalDateTime = LocalDateTime.now()): Saved {
        val name = fileName(time)
        val uri = withContext(Dispatchers.IO) { saveLocally(context, bitmap, name) } ?: return Saved.Failed
        val uploading = GoogleAuthManager(context).getDriveBackupEmail() != null
        if (uploading) DoodleUploadWorker.enqueue(context, uri, name)
        return Saved.Done(name, uploading)
    }

    /** "Saved to Pictures/DoodleFolio/Doodles and Google Drive", or why not. */
    fun message(saved: Saved): String = when (saved) {
        is Saved.Done -> if (saved.uploading) "Doodle saved to Pictures/DoodleFolio/Doodles and Google Drive"
            else "Doodle saved to Pictures/DoodleFolio/Doodles"
        Saved.Failed -> "Couldn't save the doodle"
    }

    private fun saveLocally(context: Context, bitmap: Bitmap, name: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, LOCAL_FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        }.getOrNull() ?: return null
        return try {
            val written = resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true
            if (!written) throw IOException("PNG not written")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            Log.w(TAG, "Doodle not saved: ${e.javaClass.simpleName}")
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    /**
     * The "DoodleFolio/Doodles" folder in [drive], found by its tag (so renaming or moving it in
     * Drive keeps it) and made if missing.
     */
    internal fun doodlesFolder(drive: Drive): String {
        findTagged(drive, ROLE_DRIVE_DOODLES)?.let { return it }
        val root = findTagged(drive, ROLE_DRIVE_ROOT) ?: createFolder(drive, DRIVE_ROOT_NAME, null, ROLE_DRIVE_ROOT)
        return createFolder(drive, DRIVE_FOLDER_NAME, root, ROLE_DRIVE_DOODLES)
    }

    /** "DoodleFolio/Reviewed", for marked-up PDFs (documents/ReviewShare), found and made the same way. */
    internal fun reviewedFolder(drive: Drive): String {
        findTagged(drive, ROLE_DRIVE_REVIEWED)?.let { return it }
        val root = findTagged(drive, ROLE_DRIVE_ROOT) ?: createFolder(drive, DRIVE_ROOT_NAME, null, ROLE_DRIVE_ROOT)
        return createFolder(drive, "Reviewed", root, ROLE_DRIVE_REVIEWED)
    }

    /** Puts [content] in the folder as [name], over the app's own earlier file of that name. */
    internal fun uploadOrReplace(drive: Drive, folderId: String, name: String, content: com.google.api.client.http.AbstractInputStreamContent) {
        val there = drive.files().list()
            .setQ("name='${DriveFolderRoles.escapeQueryLiteral(name)}' and '$folderId' in parents and trashed=false")
            .setSpaces("drive").setFields("files(id)").setPageSize(1).execute().files?.firstOrNull()?.id
        if (there != null) drive.files().update(there, DriveFile(), content).setFields("id").execute()
        else drive.files().create(DriveFile().apply { this.name = name; parents = listOf(folderId) }, content).setFields("id").execute()
    }

    private fun findTagged(drive: Drive, role: String): String? {
        val query = "mimeType='${DriveFolderRoles.FOLDER_MIME_TYPE}' and " +
            "appProperties has { key='${DriveFolderRoles.KEY_ROLE}' and value='$role' } and trashed=false"
        return drive.files().list().setQ(query).setSpaces("drive").setFields("files(id, createdTime)").setPageSize(10)
            .execute().files
            ?.sortedWith(compareBy<DriveFile>({ it.createdTime?.value ?: Long.MAX_VALUE }, { it.id.orEmpty() }))
            ?.firstOrNull()?.id
    }

    private fun createFolder(drive: Drive, name: String, parent: String?, role: String): String {
        val meta = DriveFile().apply {
            this.name = name
            mimeType = DriveFolderRoles.FOLDER_MIME_TYPE
            if (parent != null) parents = listOf(parent)
            appProperties = mapOf(DriveFolderRoles.KEY_ROLE to role)
        }
        return drive.files().create(meta).setFields("id").execute().id ?: throw IOException("Folder not created")
    }

    /** Puts the doodle in the folder, unless a try that lost its answer already did. */
    internal fun upload(drive: Drive, folderId: String, name: String, bytes: ByteArray) {
        val safeName = DriveFolderRoles.escapeQueryLiteral(name)
        val there = drive.files().list()
            .setQ("name='$safeName' and '$folderId' in parents and trashed=false")
            .setSpaces("drive").setFields("files(id)").setPageSize(1).execute().files
        if (!there.isNullOrEmpty()) return
        val meta = DriveFile().apply { this.name = name; parents = listOf(folderId); mimeType = "image/png" }
        drive.files().create(meta, ByteArrayContent("image/png", bytes)).setFields("id").execute()
    }

    private const val TAG = "Doodles"
}

/** Copies one saved doodle to Google Drive; waits for a connection, tried again on failure. */
class DoodleUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val uri = inputData.getString(KEY_URI)?.let(Uri::parse) ?: return@withContext Result.failure()
        val name = inputData.getString(KEY_NAME) ?: return@withContext Result.failure()
        try {
            // Disconnected since: nothing to do
            val credential = GoogleAuthManager(applicationContext).getDriveCredential() ?: return@withContext Result.success()
            // Deleted from the tablet before it went up: nothing to upload
            val bytes = applicationContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.success()
            val drive = Drive.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance(), credential)
                .setApplicationName("BooxDay").build()
            Doodles.upload(drive, Doodles.doodlesFolder(drive), name, bytes)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.FileNotFoundException) {
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Doodle upload failed: ${e.javaClass.simpleName}")
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val KEY_URI = "uri"
        private const val KEY_NAME = "name"
        private const val MAX_ATTEMPTS = 8
        private const val TAG = "DoodleUpload"

        fun enqueue(context: Context, uri: Uri, name: String) {
            val request = OneTimeWorkRequestBuilder<DoodleUploadWorker>()
                .setInputData(workDataOf(KEY_URI to uri.toString(), KEY_NAME to name))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("doodle-upload-$name", ExistingWorkPolicy.KEEP, request)
        }
    }
}
