package com.boox.day.io

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskExportDetailsTest {
    @Test fun allDetailsIndentedWithNotesOnTheirOwnLines() {
        val lines = exportDetailLines(
            TaskExportDetails(due = "Mon, Dec 21, 2026", reminder = "9:00 AM", repeat = "Every week", notes = "one\ntwo")
        )
        assertEquals(
            listOf(
                "    Due: Mon, Dec 21, 2026",
                "    Reminder: 9:00 AM",
                "    Repeat: Every week",
                "    Notes: one",
                "           two"
            ),
            lines
        )
    }

    @Test fun missingDetailsAreLeftOut() {
        assertEquals(emptyList<String>(), exportDetailLines(TaskExportDetails()))
        assertEquals(listOf("    Repeat: Daily"), exportDetailLines(TaskExportDetails(repeat = "Daily")))
    }
}
