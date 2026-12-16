package com.boox.day.io

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import com.boox.day.data.AppRepository
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.Task
import com.boox.day.editor.ui.TaskExportAction
import com.boox.day.editor.ui.TaskExportFormat
import com.boox.day.editor.ui.TaskExportScope
import com.boox.day.editor.ui.TaskExportOptions
import com.boox.day.editor.ui.taskRepeatLabel
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.TaskDueDates
import java.time.LocalTime
import com.boox.day.share.HandwrittenRows
import com.boox.day.diagnostics.Log
import java.io.File
import java.io.FileWriter
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Service for exporting tasks to various formats.
 *
 * Supports:
 * - Text format: Plain text with checkboxes (☐/☑)
 * - CSV format: Spreadsheet-compatible with headers
 *
 * Actions:
 * - Copy to clipboard
 * - Share via Android share sheet
 */
class TaskExportService(private val context: Context) {

    companion object {
        private const val TAG = "TaskExportService"
        private val DETAIL_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
        private val DETAIL_TIME: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)
        private const val CACHE_MAX_AGE_MS = 60 * 60 * 1000L  // 1 hour
    }

    private val appRepository = AppRepository(context)
    private val taskRepository = appRepository.taskRepository

    /**
     * Result of an export operation.
     */
    data class ExportResult(
        val success: Boolean,
        val taskCount: Int,
        val message: String
    )

    /**
     * Export tasks based on the selected scope, format, and action.
     *
     * @param scope The export scope (Current Page, Today, This Month, All Tasks)
     * @param format The export format (Text, CSV)
     * @param action The export action (Clipboard, Share)
     * @param dayDate The current day date (for Current Page and Today scopes)
     * @param currentTaskPageIndex The current task page index (for Current Page scope)
     * @param canvasHeight Canvas height for stroke detection (0 = skip stroke check)
     * @return ExportResult with success status and task count
     */
    fun export(
        scope: TaskExportScope,
        format: TaskExportFormat,
        action: TaskExportAction,
        dayDate: String,
        currentTaskPageIndex: Int,
        canvasHeight: Float = 0f,
        options: TaskExportOptions = TaskExportOptions()
    ): ExportResult {
        // Get tasks based on scope
        val tasks = getTasksForScope(scope, dayDate, currentTaskPageIndex, options.selectedIds)

        // Filter to only tasks with content (including handwriting-only tasks)
        val tasksWithContent = tasksWithContent(tasks, canvasHeight)

        if (tasksWithContent.isEmpty()) {
            return ExportResult(
                success = false,
                taskCount = 0,
                message = "No tasks to export"
            )
        }

        // Generate content based on format (pass canvasHeight for handwriting detection)
        val content = when (format) {
            TaskExportFormat.TEXT -> generateTextFormat(tasksWithContent, scope, canvasHeight, options.includeDetails, dayDate)
            TaskExportFormat.CSV -> generateCsvFormat(tasksWithContent, canvasHeight, options.includeDetails)
        }

        // Perform action
        return when (action) {
            TaskExportAction.CLIPBOARD -> copyToClipboard(content, tasksWithContent.size)
            TaskExportAction.SHARE -> shareContent(content, format, tasksWithContent.size)
        }
    }

    /**
     * One task as the Text export writes it with details, its subtasks under it (for emailing a
     * task from its card, 16 Dec 2026). Null when the task is not saved.
     */
    fun taskReport(taskId: String): String? {
        val task = taskRepository.getTaskById(taskId) ?: return null
        val subtasks = taskRepository.getChildTasks(taskId)
        return generateTextFormat(
            listOf(task) + subtasks, TaskExportScope.SELECTED, canvasHeight = 0f,
            includeDetails = true, dayDate = task.dayDate
        )
    }

    /**
     * The tasks with something on them. The repository's check sees ink only on pages open this
     * session, so handwriting not read yet dropped out of This Month and All Tasks; [HandwrittenRows]
     * reads the saved ink of any page.
     */
    private fun tasksWithContent(tasks: List<Task>, canvasHeight: Float): List<Task> {
        val withContent = taskRepository.filterTasksWithContent(tasks, canvasHeight).mapTo(HashSet()) { it.id }
        val handwriting = HandwrittenRows(context, AppDatabase.getDatabase(context).openHelper.readableDatabase)
        return tasks.filter { it.id in withContent || handwriting.inRow(it.pageId, it.dayDate, it.rowIndex) }
    }

    /**
     * Get tasks based on the selected scope.
     */
    private fun getTasksForScope(
        scope: TaskExportScope,
        dayDate: String,
        currentTaskPageIndex: Int,
        selectedIds: Set<String> = emptySet()
    ): List<Task> {
        return when (scope) {
            // Ticked in the Export window from the day shown (15 Dec 2026)
            TaskExportScope.SELECTED -> {
                taskRepository.getTasksForDay(dayDate).filter { it.id in selectedIds }
                    .sortedWith(compareBy({ it.taskPageIndex }, { it.rowIndex }))
            }
            TaskExportScope.CURRENT_PAGE -> {
                taskRepository.getTasksForPage(dayDate, currentTaskPageIndex)
            }
            TaskExportScope.TODAY -> {
                val today = LocalDate.now().toString()
                taskRepository.getTasksForDay(today)
            }
            TaskExportScope.THIS_MONTH -> {
                val monthPrefix = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
                taskRepository.getTasksForMonth(monthPrefix)
            }
            TaskExportScope.ALL_TASKS -> {
                taskRepository.getAllTasks()
            }
        }
    }

    /**
     * Generate plain text format with checkboxes.
     *
     * Example output:
     * ```
     * Tasks - December 11, 2025
     * ─────────────────────────
     * ☑ Buy groceries
     * ☐ [A] Call dentist
     * ☐ [Handwritten task]
     * ```
     */
    private fun generateTextFormat(
        tasks: List<Task>, scope: TaskExportScope, canvasHeight: Float,
        includeDetails: Boolean = false, dayDate: String = LocalDate.now().toString()
    ): String {
        val sb = StringBuilder()

        // Header based on scope
        val header = when (scope) {
            TaskExportScope.CURRENT_PAGE -> "Tasks - Current Page"
            TaskExportScope.TODAY -> {
                val today = LocalDate.now()
                val formatted = today.format(DateTimeFormatter.ofPattern("MMMM d, yyyy"))
                "Tasks - $formatted"
            }
            TaskExportScope.THIS_MONTH -> {
                val today = LocalDate.now()
                val formatted = today.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
                "Tasks - $formatted"
            }
            TaskExportScope.ALL_TASKS -> "All Tasks"
            TaskExportScope.SELECTED -> {
                val formatted = runCatching { LocalDate.parse(dayDate).format(DateTimeFormatter.ofPattern("MMMM d, yyyy")) }.getOrDefault(dayDate)
                "Tasks - $formatted"
            }
        }

        sb.appendLine(header)
        sb.appendLine("─".repeat(header.length))
        sb.appendLine()

        // Group tasks by date for multi-day scopes
        val groupByDate = scope == TaskExportScope.THIS_MONTH || scope == TaskExportScope.ALL_TASKS

        if (groupByDate) {
            val tasksByDate = tasks.groupBy { it.dayDate }
            val sortedDates = tasksByDate.keys.sortedDescending()

            for (date in sortedDates) {
                val dateTasks = tasksByDate[date] ?: continue

                // Date subheader
                val localDate = LocalDate.parse(date)
                val formattedDate = localDate.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))
                sb.appendLine("## $formattedDate")

                for (task in dateTasks) {
                    sb.appendLine(formatTaskAsText(task, canvasHeight))
                    if (includeDetails) detailLines(task).forEach { sb.appendLine(it) }
                }
                sb.appendLine()
            }
        } else {
            for (task in tasks) {
                sb.appendLine(formatTaskAsText(task, canvasHeight))
                if (includeDetails) detailLines(task).forEach { sb.appendLine(it) }
            }
        }

        return sb.toString().trimEnd()
    }

    /**
     * Format a single task as text.
     * Shows "[Handwritten task]" for tasks that only have strokes (no typed/converted/recognized text).
     */
    private fun formatTaskAsText(task: Task, canvasHeight: Float): String {
        val checkbox = if (task.isCompleted) "☑" else "☐"
        val priority = if (task.priority.isNotEmpty()) "[${task.priority}] " else ""
        return "${subtaskMark(task)}$checkbox $priority${taskText(task)}"
    }

    /** A subtask starts with an arrow in exports (Dec 2026), so it reads as part of the task above. */
    private fun subtaskMark(task: Task): String = if (task.parentTaskId != null) SUBTASK_MARK else ""

    /** The task's words, or a mark for handwriting with none. An empty typed text doesn't count. */
    private fun taskText(task: Task): String =
        listOf(task.typedText, task.convertedText, task.recognizedText).firstOrNull { !it.isNullOrBlank() }?.trim()
            ?: "[Handwritten task]"

    /**
     * Generate CSV format with headers.
     *
     * Columns: Date, Page, Row, Completed, Priority, Content
     */
    private fun generateCsvFormat(tasks: List<Task>, canvasHeight: Float, includeDetails: Boolean = false): String {
        val sb = StringBuilder()

        // CSV header (Include details adds Due, Reminder, Repeat and Notes, 15 Dec 2026)
        sb.appendLine("Date,Page,Row,Completed,Priority,Content" + if (includeDetails) ",Due,Reminder,Repeat,Notes" else "")

        for (task in tasks) {
            val date = task.dayDate
            val page = task.taskPageIndex + 1  // 1-indexed for users
            val row = task.rowIndex + 1  // 1-indexed for users
            val completed = if (task.isCompleted) "Yes" else "No"
            val priority = task.priority.ifEmpty { "" }
            val content = escapeCsvField(subtaskMark(task) + taskText(task))

            val details = if (includeDetails) {
                val d = taskDetails(task)
                "," + listOf(d.due, d.reminder, d.repeat, d.notes).joinToString(",") { escapeCsvField(it.orEmpty()) }
            } else ""
            sb.appendLine("$date,$page,$row,$completed,$priority,$content$details")
        }

        return sb.toString().trimEnd()
    }

    /**
     * The day's tasks with something on them, for ticking under Selected Tasks (15 Dec 2026):
     * id to the line the export would show.
     */
    fun pickableTasks(dayDate: String, canvasHeight: Float): List<Pair<String, String>> =
        tasksWithContent(taskRepository.getTasksForDay(dayDate), canvasHeight)
            .sortedWith(compareBy({ it.taskPageIndex }, { it.rowIndex }))
            // No ☐ / ☑ mark: the list has its own tick boxes; a done task says so instead
            .map { task ->
                val priority = if (task.priority.isNotEmpty()) "[${task.priority}] " else ""
                task.id to (subtaskMark(task) + priority + taskText(task) + if (task.isCompleted) " (done)" else "")
            }

    /** A task's details for Include details: due day, reminder time, repeat rule and notes. */
    private fun taskDetails(task: Task): TaskExportDetails {
        val due = TaskDueDates.toLocalDate(task.dueDay)
        val reminderMinute = task.reminderMinuteOfDay ?: runCatching {
            GlobalAppSettings.current.let { it.defaultTaskReminderHour * 60 + it.defaultTaskReminderMinute }
        }.getOrDefault(9 * 60)
        val day = TaskDueDates.toLocalDate(task.dayDate) ?: LocalDate.now()
        val repeat = task.templateId?.let { id ->
            runCatching { taskRepository.getRecurringTemplateById(id) }.getOrNull()?.let { taskRepeatLabel(it, day) }
        }
        return TaskExportDetails(
            due = due?.format(DETAIL_DAY),
            reminder = if (due != null) LocalTime.of(reminderMinute / 60, reminderMinute % 60).format(DETAIL_TIME) else null,
            repeat = repeat,
            notes = task.notes?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun detailLines(task: Task): List<String> = exportDetailLines(taskDetails(task))

    /**
     * Escape a CSV field (wrap in quotes if contains comma, quote, or newline).
     */
    private fun escapeCsvField(field: String): String {
        return if (field.contains(",") || field.contains("\"") || field.contains("\n")) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    }

    /**
     * Copy content to clipboard.
     */
    private fun copyToClipboard(content: String, taskCount: Int): ExportResult {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Tasks", content)
            clipboard.setPrimaryClip(clip)

            Log.i(TAG, "Copied $taskCount tasks to clipboard")
            ExportResult(
                success = true,
                taskCount = taskCount,
                message = "Copied $taskCount task(s) to clipboard"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy to clipboard: ${e.message}", e)
            ExportResult(
                success = false,
                taskCount = 0,
                message = "Failed to copy: ${e.message}"
            )
        }
    }

    /**
     * Share content via Android share sheet.
     */
    private fun shareContent(content: String, format: TaskExportFormat, taskCount: Int): ExportResult {
        // Clean up old cached exports before creating new one
        cleanupOldExports()

        return try {
            val mimeType: String
            val fileName: String
            val fileExtension: String

            when (format) {
                TaskExportFormat.TEXT -> {
                    mimeType = "text/plain"
                    fileName = "tasks"
                    fileExtension = "txt"
                }
                TaskExportFormat.CSV -> {
                    mimeType = "text/csv"
                    fileName = "tasks"
                    fileExtension = "csv"
                }
            }

            // Write content to a cache file
            val cacheDir = File(context.cacheDir, "exports")
            cacheDir.mkdirs()
            val file = File(cacheDir, "$fileName.$fileExtension")
            FileWriter(file).use { writer ->
                writer.write(content)
            }

            // Get content URI via FileProvider
            val contentUri = FileProvider.getUriForFile(
                context,
                "com.boox.day.provider",
                file
            )

            // Create share intent
            val shareIntent = ShareCompat.IntentBuilder(context)
                .setStream(contentUri)
                .setType(mimeType)
                .intent
                .apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

            context.startActivity(Intent.createChooser(shareIntent, "Share Tasks"))

            Log.i(TAG, "Shared $taskCount tasks as $fileExtension")
            ExportResult(
                success = true,
                taskCount = taskCount,
                message = "Shared $taskCount task(s)"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to share: ${e.message}", e)
            ExportResult(
                success = false,
                taskCount = 0,
                message = "Failed to share: ${e.message}"
            )
        }
    }

    /**
     * Delete cached export files older than CACHE_MAX_AGE_MS (1 hour).
     * Called before each share operation to prevent cache buildup.
     */
    private fun cleanupOldExports() {
        try {
            val cacheDir = File(context.cacheDir, "exports")
            if (!cacheDir.exists()) return

            val now = System.currentTimeMillis()
            val files = cacheDir.listFiles() ?: return

            var deletedCount = 0
            for (file in files) {
                if (now - file.lastModified() > CACHE_MAX_AGE_MS) {
                    if (file.delete()) {
                        deletedCount++
                    }
                }
            }

            if (deletedCount > 0) {
                Log.d(TAG, "Cleaned up $deletedCount old export files")
            }
        } catch (e: Exception) {
            // Non-critical, just log
            Log.w(TAG, "Failed to cleanup old exports: ${e.message}")
        }
    }
}

/** One task's details for Include details (15 Dec 2026); null leaves a line out. */
/** First character of a subtask line in exports and shared tasks. */
internal const val SUBTASK_MARK = "\u2192 "

internal data class TaskExportDetails(
    val due: String? = null,
    val reminder: String? = null,
    val repeat: String? = null,
    val notes: String? = null
)

/** The detail lines under a task in the Text export, indented; notes keep their own lines. */
internal fun exportDetailLines(details: TaskExportDetails): List<String> = buildList {
    details.due?.let { add("    Due: $it") }
    details.reminder?.let { add("    Reminder: $it") }
    details.repeat?.let { add("    Repeat: $it") }
    details.notes?.let { notes ->
        val lines = notes.lines()
        add("    Notes: ${lines.first()}")
        lines.drop(1).forEach { add("           $it") }
    }
}
