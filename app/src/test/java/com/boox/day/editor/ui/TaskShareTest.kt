package com.boox.day.editor.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskShareTest {
    @Test fun subjectNamesTheTask() {
        assertEquals("Shared Task: Pay rent", taskShareSubject("Pay rent"))
    }

    @Test fun recipientsSplitAndCheck() {
        assertEquals(listOf("a@b.com"), shareRecipients(" a@b.com "))
        assertEquals(listOf("a@b.com", "c@d.org"), shareRecipients("a@b.com, c@d.org"))
        assertTrue(shareRecipients("").isEmpty())
        assertTrue(shareRecipients("not an address").isEmpty())
        assertTrue(shareRecipients("a@b.com, oops").isEmpty())
    }

    @Test fun bodyIsIntroThenDetailsSubtasksAndNotes() {
        val body = taskShareBody(
            intro = "  Hi Sam, can you take this?  ",
            details = listOf("Task" to "Pay rent", "Priority" to "A"),
            subtasks = listOf(TaskCardSubtask("Find invoice", true), TaskCardSubtask("Transfer", false)),
            notes = "ok\n2026.12.15 - paid half\n"
        )
        assertEquals(
            "Hi Sam, can you take this?\n\nTask: Pay rent\nPriority: A\n\nSubtasks:\n→ [x] Find invoice\n→ [ ] Transfer\n\nNotes:\nok\n2026.12.15 - paid half",
            body
        )
    }

    @Test fun bodyWithoutIntroOrNotes() {
        assertEquals("Task: Call Ana", taskShareBody("", listOf("Task" to "Call Ana"), emptyList(), "  "))
    }
}
