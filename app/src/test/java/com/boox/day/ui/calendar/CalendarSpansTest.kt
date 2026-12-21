package com.boox.day.ui.calendar

import com.boox.day.data.db.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarSpansTest {
    private val day = 1_000_000_000_000L
    private val minute = 60_000L

    private fun event(id: String, startMin: Int, endMin: Int?) = CalendarEvent(
        id = id, calendarId = "c", calendarName = "C", title = id, dayId = "2026-12-21",
        startTime = day + startMin * minute, endTime = endMin?.let { day + it * minute }
    )

    private fun layout(vararg events: CalendarEvent) =
        layoutBlocks(events.toList(), day, day + 24 * 60 * minute).associateBy { it.event.id }

    @Test
    fun eventsApartEachTakeTheWholeWidth() {
        val blocks = layout(event("a", 9 * 60, 10 * 60), event("b", 10 * 60, 11 * 60))
        assertEquals(0, blocks.getValue("a").lane); assertEquals(1, blocks.getValue("a").lanes)
        assertEquals(0, blocks.getValue("b").lane); assertEquals(1, blocks.getValue("b").lanes)
    }

    @Test
    fun overlappingEventsShareTheWidth() {
        val blocks = layout(event("a", 9 * 60, 11 * 60), event("b", 10 * 60, 12 * 60), event("c", 11 * 60, 12 * 60))
        assertEquals(2, blocks.getValue("a").lanes)
        assertEquals(0, blocks.getValue("a").lane)
        assertEquals(1, blocks.getValue("b").lane)
        assertEquals(0, blocks.getValue("c").lane)  // a has ended: c reuses its lane
    }

    @Test
    fun eventsAreCutAtTheDayAndShortOnesStillShow() {
        val blocks = layout(event("late", 23 * 60, 26 * 60), event("open", 8 * 60, null), event("tiny", 12 * 60, 12 * 60))
        assertEquals(24 * 60, blocks.getValue("late").endMinute)
        assertEquals(8 * 60 + 30, blocks.getValue("open").endMinute)
        assertEquals(12 * 60 + 15, blocks.getValue("tiny").endMinute)
    }
}
