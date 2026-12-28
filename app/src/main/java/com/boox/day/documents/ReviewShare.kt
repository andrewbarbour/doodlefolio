package com.boox.day.documents

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.boox.day.diagnostics.Log
import com.boox.day.io.Doodles
import com.boox.day.io.ExportFiles
import com.boox.day.io.sanitizeFileName
import com.boox.day.sync.GoogleAuthManager
import com.google.api.client.http.FileContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Marked-up copies: made in app storage, then shared, saved on the tablet or sent to Google Drive. */
object ReviewShare {
    /** "Contract (reviewed 2026-12-28).pdf" */
    fun fileName(title: String, day: LocalDate): String = sanitizeFileName("${title.take(50)} (reviewed $day).pdf")

    /** A copy of the PDF with its marks, in the exports cache, which the share sheet can read. */
    suspend fun make(context: Context, store: ReviewStore, document: ReviewDocument, folder: String = "exports"): File =
        withContext(Dispatchers.IO) {
            val base = if (folder == "exports") context.cacheDir else context.filesDir
            val dir = File(base, folder).apply { mkdirs() }
            val target = File(dir, fileName(document.title, LocalDate.now()))
            ReviewPdf.export(document.file, target, store.markedPages(document.id).associateWith { store.marks(document.id, it) })
            target
        }

    /** Saves [copy] in the tablet's Documents/DoodleFolio/Reviewed; returns its name there. */
    suspend fun saveOnTablet(context: Context, copy: File): String {
        val folder = File(
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), "DoodleFolio/Reviewed"
        )
        return ExportFiles.save(context, android.net.Uri.fromFile(folder), copy.name, DriveItem.PDF, overwrite = false) { out ->
            copy.inputStream().use { it.copyTo(out) }
        }.displayName
    }

    /** Queues [copy] (in [UPLOADS]) for "DoodleFolio/Reviewed" in [email]'s Drive; it waits for a connection. */
    fun sendToDrive(context: Context, copy: File, email: String) {
        val request = OneTimeWorkRequestBuilder<ReviewUploadWorker>()
            .setInputData(workDataOf(ReviewUploadWorker.KEY_FILE to copy.absolutePath, ReviewUploadWorker.KEY_EMAIL to email))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("review-upload-${copy.name}", ExistingWorkPolicy.REPLACE, request)
    }

    const val UPLOADS = "review-uploads"
}

class ReviewUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val file = inputData.getString(KEY_FILE)?.let(::File)?.takeIf { it.isFile } ?: return@withContext Result.failure()
        val email = inputData.getString(KEY_EMAIL) ?: return@withContext Result.failure()
        try {
            val drive = Drive.Builder(
                NetHttpTransport(), GsonFactory.getDefaultInstance(), GoogleAuthManager(applicationContext).getDriveCredentialForAccount(email)
            ).setApplicationName("DoodleFolio").build()
            // The same day's copy is replaced: it is the same review, further on
            Doodles.uploadOrReplace(drive, Doodles.reviewedFolder(drive), file.name, FileContent(DriveItem.PDF, file))
            file.delete()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ReviewUpload", "Upload failed: ${e.javaClass.simpleName}")
            if (runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_FILE = "file"
        const val KEY_EMAIL = "email"
    }
}

/**
 * The line in a task's notes that leads back to the page it came from. Plain words in the notes, so
 * it follows the task to another day, another tablet or Google Tasks, and the task card makes a
 * button of it.
 */
object DocumentLink {
    data class Target(val documentId: String, val page: Int)

    private val PATTERN = Regex("""page (\d+) \[doc ([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})]""")

    /** [page] counts from 0. */
    fun line(title: String, documentId: String, page: Int) = "From \"$title\", page ${page + 1} [doc $documentId]"

    fun find(notes: String?): Target? = notes?.let { PATTERN.find(it) }?.let { m ->
        m.groupValues[1].toIntOrNull()?.let { Target(m.groupValues[2], (it - 1).coerceAtLeast(0)) }
    }
}
