package com.boox.day.documents

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.boox.day.devicesync.transport.DriveFolderRoles
import com.boox.day.diagnostics.Log
import com.boox.day.sync.GoogleAuthManager
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File

/**
 * Read access to Google Drive for the Documents page (Dec 2026, owner). Asked for on its own, only
 * when the user connects a folder, as GoogleTasksAuth does: the calendar sign-in never asks for it.
 * Google has no permission for one folder only, so this one reads the whole Drive; the app lists and
 * downloads only what is in the folder the user picks. It can't change or delete the user's files:
 * marked-up copies go up with the older permission for files the app makes (DRIVE_FILE).
 */
object DriveDocsAuth {
    private const val TAG = "DriveDocsAuth"
    val SCOPES: List<String> = listOf(DriveScopes.DRIVE_READONLY, DriveScopes.DRIVE_FILE)

    sealed class Status {
        object Granted : Status()
        class NeedsConsent(val pendingIntent: PendingIntent) : Status()
        class Failed(val reason: String) : Status()
    }

    suspend fun check(context: Context, email: String): Status = try {
        status(Identity.getAuthorizationClient(context).authorize(request(email)).await())
    } catch (e: ApiException) {
        Log.w(TAG, "Drive permission check failed: status ${e.statusCode}")
        Status.Failed("Google didn't allow it (code ${e.statusCode})")
    }

    fun consentResult(context: Context, data: Intent?): Status = try {
        status(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: ApiException) {
        Log.w(TAG, "Drive permission not given: status ${e.statusCode}")
        Status.Failed("Google Drive wasn't allowed (code ${e.statusCode})")
    }

    fun credential(context: Context, email: String): GoogleAccountCredential =
        GoogleAccountCredential.usingOAuth2(context, listOf(DriveScopes.DRIVE_READONLY)).apply {
            selectedAccount = Account(email, GOOGLE_ACCOUNT_TYPE)
        }

    internal fun request(email: String): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(SCOPES.map { Scope(it) })
            .setAccount(Account(email, GOOGLE_ACCOUNT_TYPE))
            .build()

    private fun status(result: AuthorizationResult): Status {
        val pending = result.pendingIntent
        return when {
            result.hasResolution() && pending != null -> Status.NeedsConsent(pending)
            DriveScopes.DRIVE_READONLY in result.grantedScopes -> Status.Granted
            else -> Status.Failed("Google Drive wasn't allowed")
        }
    }

    /** The Google account Documents reads from: the one for backup, else the calendar's. */
    fun account(context: Context): String? =
        GoogleAuthManager(context).let { it.getDriveBackupEmail() ?: it.getUserEmail() }

    private const val GOOGLE_ACCOUNT_TYPE = "com.google"
}

/** A PDF or Google Doc in the chosen folder. [version] changes when its contents do. */
@Serializable
data class DriveItem(val id: String, val name: String, val mimeType: String, val version: String, val modified: Long) {
    val isGoogleDoc: Boolean get() = mimeType == GOOGLE_DOC
    /** The name without ".pdf". */
    val title: String get() = documentTitle(name)

    companion object {
        const val GOOGLE_DOC = "application/vnd.google-apps.document"
        const val PDF = "application/pdf"
    }
}

internal fun documentTitle(fileName: String): String =
    (if (fileName.endsWith(".pdf", ignoreCase = true)) fileName.dropLast(4) else fileName).trim().ifBlank { "Document" }

data class DriveFolder(val id: String, val name: String)

/** Lists and downloads from Google Drive. Every call goes to the network and may throw. */
class DriveDocuments(context: Context, email: String) {
    private val drive = Drive.Builder(
        NetHttpTransport(), GsonFactory.getDefaultInstance(), DriveDocsAuth.credential(context.applicationContext, email)
    ).setApplicationName("DoodleFolio").build()

    /** The folders inside [parent]: a folder id, [ROOT] or [SHARED]. */
    suspend fun folders(parent: String): List<DriveFolder> = withContext(Dispatchers.IO) {
        list(foldersQuery(parent), "files(id, name)").map { DriveFolder(it.id, it.name.orEmpty()) }
    }

    suspend fun documents(folderId: String): List<DriveItem> = withContext(Dispatchers.IO) {
        list(documentsQuery(folderId), "files(id, name, mimeType, md5Checksum, modifiedTime)").map { it.toItem() }
    }

    suspend fun item(id: String): DriveItem = withContext(Dispatchers.IO) {
        drive.files().get(id).setFields("id, name, mimeType, md5Checksum, modifiedTime").setSupportsAllDrives(true).execute().toItem()
    }

    private fun com.google.api.services.drive.model.File.toItem(): DriveItem {
        val modified = modifiedTime?.value ?: 0L
        return DriveItem(id, name.orEmpty(), mimeType, md5Checksum ?: modified.toString(), modified)
    }

    /** Saves [item] to [target]; a Google Doc arrives as a PDF. */
    suspend fun download(item: DriveItem, target: File) = withContext(Dispatchers.IO) {
        target.outputStream().use { out ->
            if (item.isGoogleDoc) drive.files().export(item.id, DriveItem.PDF).executeMediaAndDownloadTo(out)
            else drive.files().get(item.id).setSupportsAllDrives(true).executeMediaAndDownloadTo(out)
        }
    }

    private fun list(query: String, fields: String): List<com.google.api.services.drive.model.File> {
        val all = ArrayList<com.google.api.services.drive.model.File>()
        var token: String? = null
        do {
            val page = drive.files().list().setQ(query).setSpaces("drive").setFields("nextPageToken, $fields")
                .setOrderBy("name_natural").setPageSize(200).setPageToken(token)
                .setSupportsAllDrives(true).setIncludeItemsFromAllDrives(true).execute()
            page.files?.let { all += it }
            token = page.nextPageToken
        } while (token != null && all.size < MAX_FILES)
        return all
    }

    companion object {
        const val ROOT = "root"
        const val SHARED = "shared-with-me"
        private const val MAX_FILES = 2000

        internal fun foldersQuery(parent: String): String {
            val where = if (parent == SHARED) "sharedWithMe=true" else "'${DriveFolderRoles.escapeQueryLiteral(parent)}' in parents"
            return "$where and mimeType='${DriveFolderRoles.FOLDER_MIME_TYPE}' and trashed=false"
        }

        internal fun documentsQuery(folderId: String): String =
            "'${DriveFolderRoles.escapeQueryLiteral(folderId)}' in parents and " +
                "(mimeType='${DriveItem.PDF}' or mimeType='${DriveItem.GOOGLE_DOC}') and trashed=false"

        /** What went wrong, in words for the page. */
        fun explain(e: Throwable): String = when (e) {
            is com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException ->
                "Google Drive needs you to allow access again. Tap Change folder."
            is com.google.api.client.googleapis.json.GoogleJsonResponseException -> when (e.statusCode) {
                404 -> "That's no longer in Google Drive."
                401 -> "Google Drive needs you to sign in again."
                403 -> if (e.details?.errors.orEmpty().any { it.reason == "exportSizeLimitExceeded" })
                    "This Google Doc is too big for Google to turn into a PDF." else "Google Drive refused access (403)."
                else -> "Google Drive had a problem (${e.statusCode}). Try again."
            }
            is java.io.IOException -> "Couldn't reach Google Drive. Check the connection."
            else -> "Something went wrong. Try again."
        }
    }
}
