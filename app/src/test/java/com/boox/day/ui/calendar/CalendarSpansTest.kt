package com.boox.day.ui.calendar

import com.boox.day.data.db.CalendarEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarSpansTest {
    private val zone = ZoneId.of("UTC")
    private fun at(hour: Int, minute: Int = 0) =
        ZonedDateTime.of(2026, 12, 22, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun event(start: Long, end: Long?, allDay: Boolean = false) = CalendarEvent(
        id = "e", calendarId = "c", calendarName = "C", title = "Team review", dayId = "2026-12-22",
        startTime = start, endTime = end, isAllDay = allDay
    )

    @Test
    fun timeShowsStartAndEnd() {
        assertEquals("17:00 – 18:30", dayEventTime(event(at(17), at(18, 30)), use24Hour = true, zone = zone))
    }

    @Test
    fun allDayAndOpenEndedEvents() {
        assertEquals("All day", dayEventTime(event(at(0), null, allDay = true), use24Hour = true, zone = zone))
        assertEquals("9:15", dayEventTime(event(at(9, 15), null), use24Hour = true, zone = zone))
        assertEquals("9:15", dayEventTime(event(at(9, 15), at(9, 15)), use24Hour = true, zone = zone))
    }
}
