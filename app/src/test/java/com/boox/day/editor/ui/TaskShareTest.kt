package com.boox.day.editor.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskShareTest {
    @Test
    fun subjectNamesTheTask() {
        assertEquals("Shared Task: Pay rent", taskShareSubject("Pay rent"))
    }
}
