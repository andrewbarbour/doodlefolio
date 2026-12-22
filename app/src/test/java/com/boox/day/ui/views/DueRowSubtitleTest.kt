package com.boox.day.ui.views

import com.boox.day.data.db.Task
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DueRowSubtitleTest {
    private fun task(due: String?) = Task(dayDate = "2026-12-21", taskPageIndex = 0, rowIndex = 0, pageId = "p", dueDay = due)

    @Test
    fun todayListShowsTheDayItIsWrittenOn() {
        assertEquals("From: 2026-12-21", dueRowSubtitle(task("2026-12-24"), all = false))
    }

    @Test
    fun allListShowsTheDueDate() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.UK)
        try {
            assertEquals("Due Thu 24 Dec", dueRowSubtitle(task("2026-12-24"), all = true))
        } finally {
            Locale.setDefault(saved)
        }
    }
}
