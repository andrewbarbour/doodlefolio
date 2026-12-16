package com.boox.day.editor.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.boox.day.io.TaskExportService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Subject of an emailed task. */
internal fun taskShareSubject(name: String) = "Shared Task: $name"

/**
 * Email a task (16 Dec 2026): the share icon on the task card opens the mail app with a new message,
 * subject "Shared Task: <name>", and as body the task as the Export window writes it with details
 * (due, reminder, repeat, notes) and its subtasks. The person adds the address and sends it there.
 */
internal suspend fun emailTask(context: Context, taskId: String, name: String) {
    val body = withContext(Dispatchers.IO) {
        runCatching { TaskExportService(context).taskReport(taskId) }.getOrNull()
    } ?: name
    val intent = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_SUBJECT, taskShareSubject(name))
        putExtra(Intent.EXTRA_TEXT, body)
        // Only email apps, not every app that takes text
        selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No email app is set up. Add an account in an email app, such as Gmail.", Toast.LENGTH_LONG).show()
    }
}
