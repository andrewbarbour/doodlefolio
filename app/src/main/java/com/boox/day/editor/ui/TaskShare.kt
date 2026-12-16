package com.boox.day.editor.ui

/*
 * Share a task by email (15 Dec 2026): the share button at the task card's top right asks for an
 * address and a short introduction, then hands the email to the tablet's mail app, filled in. The
 * person sends it from there. Subject "Shared Task: <name>"; the body is the introduction, then the
 * task's details as the card shows them.
 */

internal const val SHARE_INTRO_MAX = 500
internal const val SHARE_EMAIL_MAX = 200

/** The last addresses used, offered again on the next share (until the app restarts). */
internal var lastShareEmail: String = ""

internal fun taskShareSubject(taskName: String): String = "Shared Task: $taskName"

/** The addresses typed, split at commas, semicolons or spaces; empty when any of them looks wrong. */
internal fun shareRecipients(typed: String): List<String> {
    val parts = typed.split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    return if (parts.isNotEmpty() && parts.all { EMAIL.matches(it) }) parts else emptyList()
}

private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

/**
 * The email's body: [intro] (if any), a blank line, then one "Label: value" line per detail, the
 * subtasks as a checklist and the notes last.
 */
internal fun taskShareBody(
    intro: String,
    details: List<Pair<String, String>>,
    subtasks: List<TaskCardSubtask>,
    notes: String?
): String = buildString {
    val opening = intro.trim()
    if (opening.isNotEmpty()) append(opening).append("\n\n")
    details.forEach { (label, value) -> append(label).append(": ").append(value).append('\n') }
    if (subtasks.isNotEmpty()) {
        append("\nSubtasks:\n")
        subtasks.forEach { append(com.boox.day.io.SUBTASK_MARK).append(if (it.done) "[x] " else "[ ] ").append(it.words).append('\n') }
    }
    val text = notes?.trim().orEmpty()
    if (text.isNotEmpty()) append("\nNotes:\n").append(text).append('\n')
}.trimEnd()
