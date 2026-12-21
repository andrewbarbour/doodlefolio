package com.boox.day.ui.calendar

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.boox.day.data.datastore.AppSettings
import com.boox.day.data.db.CalendarEvent
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** What the calendar area shows (Dec 2026): one day, one week or the whole month. */
enum class CalendarSpan(val label: String) {
    Day("Day"), Week("Week"), Month("Month");

    companion object {
        private const val PREFS = "calendar_span"
        private const val KEY = "span"

        /** The span shown last; Month the first time. */
        fun remembered(context: Context): CalendarSpan {
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            return entries.firstOrNull { it.name == saved } ?: Month
        }

        fun remember(context: Context, span: CalendarSpan) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, span.name).apply()
        }
    }
}

private val Ink get() = EInkTheme.Colors.primary
private val Paper get() = EInkTheme.Colors.background

/** Day | Week | Month, in the day header where the Week button was. The chosen one is filled black. */
@Composable
fun CalendarSpanSwitch(selected: CalendarSpan, onSelect: (CalendarSpan) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .padding(start = 6.dp)
            .height(34.dp)
            .border(1.dp, Ink, RoundedCornerShape(4.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CalendarSpan.entries.forEachIndexed { index, span ->
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Ink))
            val chosen = span == selected
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (chosen) Ink else Paper, segmentShape(index))
                    .noRippleClickable { if (!chosen) onSelect(span) }
                    .semantics { contentDescription = "${span.label} view" }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = span.label,
                    fontSize = EInkTheme.Typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (chosen) Paper else Ink,
                    maxLines = 1
                )
            }
        }
    }
}

private fun segmentShape(index: Int) = when (index) {
    0 -> RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)
    CalendarSpan.entries.lastIndex -> RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
    else -> RoundedCornerShape(0.dp)
}

/** ‹ title › above the Day and Week views; the arrows move one day or one week. */
@Composable
private fun StepBar(title: String, onStep: (Int) -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") { onStep(-1) }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontSize = EInkTheme.Typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        trailing?.invoke()
        StepArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") { onStep(1) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink))
}

@Composable
private fun StepArrow(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(44.dp).noRippleClickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = Ink, modifier = Modifier.size(30.dp))
    }
}

private fun timeText(millis: Long, use24Hour: Boolean): String {
    val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime()
    val pattern = if (use24Hour) "H:mm" else if (time.minute == 0) "h a" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())).lowercase(Locale.getDefault())
}

/** All-day events first, then by start time. */
private fun List<CalendarEvent>.inDayOrder(): List<CalendarEvent> =
    sortedWith(compareBy<CalendarEvent>({ !it.isAllDay }, { it.startTime }, { it.title }))

/**
 * The week of the selected day in the calendar area (Dec 2026): seven columns with each day's events.
 * Tapping a day selects it; "Full week" opens the Week page with tasks.
 */
@Composable
fun WeekSpanView(
    selectedDate: String,
    today: String,
    firstDay: AppSettings.FirstDayOfWeek,
    use24Hour: Boolean,
    refreshKey: Any?,
    eventsFor: suspend (String) -> List<CalendarEvent>,
    onDateSelected: (String) -> Unit,
    onStep: (Int) -> Unit,
    onOpenWeekPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = remember(selectedDate) { runCatching { LocalDate.parse(selectedDate) }.getOrElse { LocalDate.now() } }
    val start = remember(selected, firstDay) { firstDay.weekStart(selected) }
    val days = remember(start) { (0L until 7L).map { start.plusDays(it) } }
    val events by produceState(initialValue = emptyMap<LocalDate, List<CalendarEvent>>(), start, refreshKey) {
        value = days.associateWith { day -> runCatching { eventsFor(day.toString()) }.getOrDefault(emptyList()).inDayOrder() }
    }
    val title = remember(start) {
        val end = start.plusDays(6)
        val month = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
        if (start.month == end.month) "${start.dayOfMonth} – ${end.dayOfMonth} ${month.format(end)} ${end.year}"
        else "${start.dayOfMonth} ${month.format(start)} – ${end.dayOfMonth} ${month.format(end)} ${end.year}"
    }

    Column(modifier.background(Paper)) {
        StepBar(title, onStep) {
            Text(
                text = "Full week",
                fontSize = EInkTheme.Typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = Ink,
                maxLines = 1,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .border(1.dp, Ink, RoundedCornerShape(4.dp))
                    .noRippleClickable { onOpenWeekPage() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            days.forEachIndexed { index, day ->
                if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(EInkTheme.Colors.lightGray))
                WeekDayColumn(
                    day = day,
                    isSelected = day == selected,
                    isToday = day.toString() == today,
                    events = events[day].orEmpty(),
                    use24Hour = use24Hour,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .noRippleClickable { onDateSelected(day.toString()) }
                )
            }
        }
    }
}

@Composable
private fun WeekDayColumn(
    day: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    events: List<CalendarEvent>,
    use24Hour: Boolean,
    modifier: Modifier
) {
    Column(modifier.padding(horizontal = 3.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 4.dp)
                .background(if (isSelected) Ink else Paper, RoundedCornerShape(6.dp))
                .then(if (isToday && !isSelected) Modifier.border(1.dp, Ink, RoundedCornerShape(6.dp)) else Modifier)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val color = if (isSelected) Paper else Ink
            Text(
                text = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                fontSize = EInkTheme.Typography.bodySmall,
                color = color,
                maxLines = 1
            )
            Text(
                text = day.dayOfMonth.toString(),
                fontSize = EInkTheme.Typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            events.forEach { event ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, Ink, RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (event.isAllDay) "All day" else timeText(event.startTime, use24Hour),
                        fontSize = EInkTheme.Typography.labelSmall,
                        color = EInkTheme.Colors.darkGray,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                    Text(
                        text = event.title.ifBlank { "(No title)" },
                        fontSize = EInkTheme.Typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val HOUR_HEIGHT: Dp = 56.dp
private const val FIRST_SHOWN_HOUR = 7

/**
 * The selected day as a timeline of hours in the calendar area (Dec 2026). All-day events sit above
 * the hours; events at the same time share the width.
 */
@Composable
fun DaySpanView(
    selectedDate: String,
    use24Hour: Boolean,
    refreshKey: Any?,
    eventsFor: suspend (String) -> List<CalendarEvent>,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val date = remember(selectedDate) { runCatching { LocalDate.parse(selectedDate) }.getOrElse { LocalDate.now() } }
    val events by produceState(initialValue = emptyList<CalendarEvent>(), selectedDate, refreshKey) {
        value = runCatching { eventsFor(selectedDate) }.getOrDefault(emptyList()).inDayOrder()
    }
    val allDay = events.filter { it.isAllDay }
    val timed = events.filter { !it.isAllDay }
    val title = remember(date) {
        date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault()))
    }
    val zone = ZoneId.systemDefault()
    val dayStart = remember(date) { date.atStartOfDay(zone).toInstant().toEpochMilli() }
    val dayEnd = remember(date) { date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() }
    val blocks = remember(timed, dayStart) { layoutBlocks(timed, dayStart, dayEnd) }

    val scroll = rememberScrollState()
    val hourPx = with(LocalDensity.current) { HOUR_HEIGHT.toPx() }
    LaunchedEffect(selectedDate, blocks.isNotEmpty()) {
        // Opens at the first event (an hour before it), or at 7 am on a day without events
        val firstMinute = blocks.minOfOrNull { it.startMinute }
        val hour = if (firstMinute == null) FIRST_SHOWN_HOUR else maxOf(0, firstMinute / 60 - 1)
        scroll.scrollTo((hour * hourPx).toInt())
    }

    Column(modifier.background(Paper)) {
        StepBar(title, onStep)
        if (allDay.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(start = 56.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                allDay.forEach { event -> EventBlockText(event, "All day", Modifier.fillMaxWidth()) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(EInkTheme.Colors.lightGray))
        }
        Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)) {
            Column(Modifier.fillMaxWidth()) {
                for (hour in 0 until 24) {
                    Row(Modifier.fillMaxWidth().height(HOUR_HEIGHT)) {
                        Text(
                            text = hourLabel(hour, use24Hour),
                            modifier = Modifier.width(52.dp).padding(end = 4.dp),
                            textAlign = TextAlign.End,
                            fontSize = EInkTheme.Typography.labelSmall,
                            color = EInkTheme.Colors.darkGray,
                            maxLines = 1
                        )
                        Box(Modifier.weight(1f).height(1.dp).background(EInkTheme.Colors.lightGray))
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(HOUR_HEIGHT * 24).padding(start = 56.dp, end = 6.dp)) {
                val width = maxWidth
                blocks.forEach { block ->
                    val laneWidth = width / block.lanes
                    val top = HOUR_HEIGHT * (block.startMinute / 60f)
                    val height = (HOUR_HEIGHT * ((block.endMinute - block.startMinute) / 60f)).coerceAtLeast(26.dp)
                    val start = block.event.startTime
                    EventBlockText(
                        event = block.event,
                        time = timeText(start, use24Hour) + (block.event.endTime?.let { " – " + timeText(it, use24Hour) } ?: ""),
                        modifier = Modifier
                            .offset(x = laneWidth * block.lane, y = top)
                            .width(laneWidth - 2.dp)
                            .height(height)
                    )
                }
            }
        }
    }
}

@Composable
private fun EventBlockText(event: CalendarEvent, time: String, modifier: Modifier) {
    Column(
        modifier
            .background(Paper, RoundedCornerShape(4.dp))
            .border(1.dp, Ink, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = event.title.ifBlank { "(No title)" },
            fontSize = EInkTheme.Typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = time,
            fontSize = EInkTheme.Typography.labelSmall,
            color = EInkTheme.Colors.darkGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun hourLabel(hour: Int, use24Hour: Boolean): String = when {
    use24Hour -> "%02d:00".format(hour)
    hour == 0 -> "12 am"
    hour < 12 -> "$hour am"
    hour == 12 -> "12 pm"
    else -> "${hour - 12} pm"
}

/** One timed event placed on the day: minutes from midnight, and its lane among events that overlap it. */
internal data class DayBlock(
    val event: CalendarEvent,
    val startMinute: Int,
    val endMinute: Int,
    val lane: Int,
    val lanes: Int
)

/**
 * Places timed events on the day: each takes the first free lane, and every event in a group of
 * events that overlap one another gets that group's number of lanes. Events running past midnight
 * are cut at the day's edges; an event without an end lasts 30 minutes.
 */
internal fun layoutBlocks(events: List<CalendarEvent>, dayStart: Long, dayEnd: Long): List<DayBlock> {
    data class Span(val event: CalendarEvent, val start: Int, val end: Int)
    val minute = 60_000L
    val spans = events.map { event ->
        val start = ((event.startTime.coerceIn(dayStart, dayEnd) - dayStart) / minute).toInt()
        val rawEnd = event.endTime ?: (event.startTime + 30 * minute)
        val end = ((rawEnd.coerceIn(dayStart, dayEnd) - dayStart) / minute).toInt()
        Span(event, start, maxOf(end, start + 15))
    }.sortedWith(compareBy({ it.start }, { -it.end }))

    val result = mutableListOf<DayBlock>()
    var group = mutableListOf<Pair<Span, Int>>()
    var groupEnd = -1
    fun closeGroup() {
        val lanes = (group.maxOfOrNull { it.second } ?: -1) + 1
        group.forEach { (span, lane) -> result += DayBlock(span.event, span.start, span.end, lane, lanes) }
        group = mutableListOf()
    }
    val laneEnds = mutableListOf<Int>()
    for (span in spans) {
        if (span.start >= groupEnd && group.isNotEmpty()) {
            closeGroup()
            laneEnds.clear()
        }
        val lane = laneEnds.indexOfFirst { it <= span.start }.takeIf { it >= 0 } ?: laneEnds.size.also { laneEnds += 0 }
        laneEnds[lane] = span.end
        group += span to lane
        groupEnd = maxOf(groupEnd, span.end)
    }
    if (group.isNotEmpty()) closeGroup()
    return result
}
