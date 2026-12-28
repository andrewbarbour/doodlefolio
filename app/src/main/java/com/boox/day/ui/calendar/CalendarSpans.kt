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
fun CalendarSpanSwitch(
    selected: CalendarSpan,
    onSelect: (CalendarSpan) -> Unit,
    modifier: Modifier = Modifier,
    /** Upright, Day is the right panel's Events tab, so only Week | Month are here. */
    spans: List<CalendarSpan> = CalendarSpan.entries
) {
    Row(
        modifier = modifier
            .padding(start = 6.dp)
            .height(34.dp)
            .border(1.dp, Ink, RoundedCornerShape(4.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        spans.forEachIndexed { index, span ->
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Ink))
            val chosen = span == selected
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (chosen) Ink else Paper, segmentShape(index, spans.lastIndex))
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

private fun segmentShape(index: Int, last: Int) = when (index) {
    0 -> RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)
    last -> RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
    else -> RoundedCornerShape(0.dp)
}

/** ‹ title › above the Day and Week views; the arrows move one day or one week. */
@Composable
internal fun StepBar(title: String, onStep: (Int) -> Unit, trailing: @Composable (() -> Unit)? = null) {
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

/**
 * The selected day's events in the calendar area (Dec 2026), like the Events tab: the start and end
 * time on the first line, the event's name below it, and a line under each event. Only the events,
 * not the hours of the day.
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
    val title = remember(date) {
        date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault()))
    }

    Column(modifier.background(Paper)) {
        StepBar(title, onStep)
        DayEventsList(events, use24Hour, Modifier.fillMaxWidth().weight(1f))
    }
}

/** One day's events, in the Day view and in the right panel's Events tab. */
@Composable
internal fun DayEventsList(
    events: List<CalendarEvent>,
    use24Hour: Boolean,
    modifier: Modifier = Modifier,
    emptyText: String = "No events",
    sidePadding: Dp = 20.dp,
    onEventClick: ((CalendarEvent) -> Unit)? = null
) {
    if (events.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(text = emptyText, fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.darkGray)
        }
        return
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        events.inDayOrder().forEach { event ->
            DayEventRow(
                event, use24Hour,
                Modifier
                    .then(if (onEventClick != null) Modifier.noRippleClickable { onEventClick(event) } else Modifier)
                    .padding(horizontal = sidePadding)
            )
        }
    }
}

@Composable
private fun DayEventRow(event: CalendarEvent, use24Hour: Boolean, modifier: Modifier) {
    Column(Modifier.fillMaxWidth().then(modifier)) {
        Text(
            text = dayEventTime(event, use24Hour),
            modifier = Modifier.padding(top = 12.dp),
            fontSize = EInkTheme.Typography.bodyMedium,
            color = EInkTheme.Colors.darkGray,
            maxLines = 1
        )
        Text(
            text = event.title.ifBlank { "(No title)" },
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            fontSize = EInkTheme.Typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(EInkTheme.Colors.darkGray))
    }
}

/** "5:00 PM – 6:00 PM" (or "17:00 – 18:00"); "All day"; only the start when there is no end. */
internal fun dayEventTime(event: CalendarEvent, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    if (event.isAllDay) return "All day"
    val format = DateTimeFormatter.ofPattern(if (use24Hour) "H:mm" else "h:mm a", Locale.getDefault())
    fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).format(format)
    val start = at(event.startTime)
    val end = event.endTime?.takeIf { it > event.startTime }?.let(::at) ?: return start
    return "$start – $end"
}
