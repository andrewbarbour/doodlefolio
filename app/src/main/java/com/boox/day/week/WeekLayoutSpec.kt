package com.boox.day.week

import com.boox.day.ui.theme.LayoutProfiles

/**
 * How the Week page adapts to a screen (Nov 2026, owner's decision D7): tablets keep two columns of
 * four cells; narrow 1:2 portrait Palma handhelds switch to seven full-width vertical day bands in
 * one column ([singleColumn]) with overdue surfaced cleanly in the header.
 */
data class WeekLayoutSpec(
    /** Lines under a day's title. */
    val linesPerDay: Int,
    /** Short header, short times, the repeat mark as an icon. */
    val compact: Boolean,
    val headerDp: Int,
    val titleDp: Int,
    val lineDp: Int,
    val timeColumnDp: Int,
    /** The time column when events show start and end, "9:00 – 10:30 AM" (Dec 2026). */
    val rangeColumnDp: Int = timeColumnDp,
    /** Single-column 7-band vertical stack for BOOX Palma 3 (1:2 portrait). */
    val singleColumn: Boolean = false
) {
    companion object {
        private const val COMPACT_BELOW_WIDTH_DP = 640
        private const val CELLS_DOWN = 4
        private const val SINGLE_COLUMN_DAYS = 7
        private const val CELL_PADDING_DP = 8
        private const val SHEET_ROW_DP = 48
        /** The sheet's title, buttons and padding. */
        private const val SHEET_FRAME_DP = 130
        /** As high as other popups may go. */
        private const val SHEET_SCREEN_SHARE = 0.82f

        /** Rows the Day sheet holds, so a busy day opens whole where the screen allows (owner, 5 Nov 2026). */
        fun sheetRows(heightDp: Int): Int = ((heightDp * SHEET_SCREEN_SHARE - SHEET_FRAME_DP) / SHEET_ROW_DP).toInt()

        fun of(widthDp: Int, heightDp: Int): WeekLayoutSpec {
            if (LayoutProfiles.isPalmaDimensions(widthDp.toFloat(), heightDp.toFloat())) {
                val header = 52
                val title = 26
                val line = 22
                val band = (heightDp - header) / SINGLE_COLUMN_DAYS
                return WeekLayoutSpec(
                    linesPerDay = ((band - title - CELL_PADDING_DP) / line).coerceAtLeast(2),
                    compact = true,
                    headerDp = header,
                    titleDp = title,
                    lineDp = line,
                    timeColumnDp = 62,
                    rangeColumnDp = 104,
                    singleColumn = true
                )
            }
            val compact = widthDp < COMPACT_BELOW_WIDTH_DP
            val header = if (compact) 48 else 56
            val title = if (compact) 28 else 30
            val line = if (compact) 24 else 25
            val cell = (heightDp - header) / CELLS_DOWN
            return WeekLayoutSpec(
                linesPerDay = (cell - title - CELL_PADDING_DP) / line,
                compact = compact,
                headerDp = header,
                titleDp = title,
                lineDp = line,
                timeColumnDp = if (compact) 54 else 76,
                rangeColumnDp = if (compact) 98 else 150,
                singleColumn = false
            )
        }

        /**
         * An event's start and end (Dec 2026): "9:00 – 10:30 AM", "11:00 AM – 1:00 PM", "9 – 10:30a" on
         * a compact page, "9:00 – 10:30" with the 24-hour setting. Just the start with no end.
         */
        fun rangeText(start: Int, end: Int?, use24Hour: Boolean, compact: Boolean): String {
            if (end == null) return timeText(start, use24Hour, compact)
            val sameHalf = (start < 720) == (end < 720)
            if (use24Hour || !sameHalf) return timeText(start, use24Hour, compact) + " \u2013 " + timeText(end, use24Hour, compact)
            val hour12 = (start / 60).let { if (it % 12 == 0) 12 else it % 12 }
            val startText = if (compact && start % 60 == 0) "$hour12" else "%d:%02d".format(hour12, start % 60)
            return startText + " \u2013 " + timeText(end, use24Hour, compact)
        }

        /** "9:00 AM", or "9a" and "1:30p" on a compact page; "13:00" with the 24-hour setting. */
        fun timeText(minuteOfDay: Int, use24Hour: Boolean, compact: Boolean): String {
            val hour = minuteOfDay / 60
            val minute = minuteOfDay % 60
            if (use24Hour) return "%d:%02d".format(hour, minute)
            val hour12 = if (hour % 12 == 0) 12 else hour % 12
            val morning = hour < 12
            return when {
                !compact -> "%d:%02d %s".format(hour12, minute, if (morning) "AM" else "PM")
                minute == 0 -> "$hour12${if (morning) "a" else "p"}"
                else -> "%d:%02d%s".format(hour12, minute, if (morning) "a" else "p")
            }
        }
    }
}
