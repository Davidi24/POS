package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.*
import kotlin.time.Instant

// Admin Hub → Shifts → Week (user, 2026-12-02: "inside Monday: who works in the morning, who in the afternoon; the hours on the
// left; the people who work are there and you can add another person; manage it by week or by month"). The hours run down the
// left, the seven days across, and each day holds its shifts at their times like the day window: a card per shift (a usual
// shift, or the same hours someone was put on) with who works it and a + to add another person. A usual shift that runs that
// day with nobody on it yet shows dashed, ready to fill. A day's head opens the day window, a person opens their shift.

private val GridLine = Color(0xFFEDF0EA)
private val TodayTint = Color(0xFFF4F9F1)
private val PastTint = Color(0xFFFAFBF9)
private val HeadHeight = 76.dp
private val HourHeight = 64.dp
private val PersonHeight = 26.dp
/** A day is at least this wide; below it the days slide sideways while the hours stay. */
private val DayMin = 150.dp

/** One card on the week: a shift's hours on a day and who works them. [lane]/[lanes] place it beside shifts at the same time. */
private class Slot(
    val from: Int, val to: Int, val start: LocalTime, val end: LocalTime, val template: ShiftTemplate?, val items: List<ShiftItem>
) {
    var lane = 0
    var lanes = 1
}

private fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute
private fun timeOf(minute: Int) = LocalTime((minute / 60) % 24, minute % 60)

/** A day's cards: its shifts grouped by the same hours, plus (when [planning]) the usual shifts running that day nobody is on yet. */
private fun slotsOf(
    day: LocalDate, items: List<ShiftItem>, templates: List<ShiftTemplate>, zone: TimeZone, now: Instant, planning: Boolean, today: LocalDate
): List<Slot> {
    val nowMinute = (now - day.atStartOfDayIn(zone)).inWholeMinutes.toInt()
    val placed = items.mapNotNull { item ->
        val startAt = item.start?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@mapNotNull null
        val from = minuteOf(startAt.toLocalDateTime(zone).time)
        val endAt = (item.scheduledEnd ?: item.endedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val length = when {
            endAt != null -> (endAt - startAt).inWholeMinutes.toInt()
            item.active -> nowMinute - from
            else -> 60
        }.coerceAtLeast(30)
        Triple(from, from + length, item)
    }
    val slots = placed.groupBy { it.first to it.second }.map { (key, group) ->
        val (from, to) = key
        val start = timeOf(from)
        val end = timeOf(to)
        Slot(from, to, start, end, templates.firstOrNull { it.start == start && it.end == end }, group.map { it.third }.sortedBy { it.userName.lowercase() })
    }.toMutableList()
    if (planning && day >= today) {
        templates.runningOn(day).forEach { t ->
            val from = minuteOf(t.start)
            val to = from + t.minutes.toInt()
            if (day == today && to <= nowMinute) return@forEach
            if (slots.none { it.from == from && it.to == to }) slots += Slot(from, to, t.start, t.end, t, emptyList())
        }
    }
    // Side by side when they meet, the way a calendar does it: each group of shifts that touch shares the width.
    val sorted = slots.sortedWith(compareBy({ it.from }, { -(it.to - it.from) }))
    val cluster = mutableListOf<Slot>()
    val laneEnds = mutableListOf<Int>()
    var clusterEnd = -1
    fun close() {
        cluster.forEach { it.lanes = laneEnds.size.coerceAtLeast(1) }
        cluster.clear(); laneEnds.clear()
    }
    sorted.forEach { slot ->
        if (cluster.isNotEmpty() && slot.from >= clusterEnd) close()
        val free = laneEnds.indexOfFirst { it <= slot.from }
        slot.lane = if (free >= 0) { laneEnds[free] = slot.to; free } else { laneEnds += slot.to; laneEnds.size - 1 }
        cluster += slot
        clusterEnd = maxOf(clusterEnd, slot.to)
    }
    close()
    return sorted
}

/**
 * The week on the clock. [items] are the shifts the filters leave; [allItems] every shift (to say who already works a day);
 * [addable] the people who can be put on a shift here. [planning] shows usual shifts nobody is on yet (no filter on).
 */
@Composable
internal fun WeekSchedule(
    days: List<LocalDate>, items: List<ShiftItem>, allItems: List<ShiftItem>, addable: List<ShiftStaff>, planning: Boolean,
    zone: TimeZone, today: LocalDate, now: Instant, canAdd: Boolean, phone: Boolean,
    onDay: (LocalDate) -> Unit, onOpen: (ShiftItem) -> Unit, onAdd: (ShiftStaff, LocalDate, LocalTime, LocalTime) -> Unit
) {
    val templates by ShiftTemplates.all.collectAsState()
    val byDay = days.associateWith { day -> items.filter { it.start.localDate(zone) == day } }
    val slots = days.associateWith { day -> slotsOf(day, byDay[day].orEmpty(), templates, zone, now, planning && canAdd, today) }
    // The hours shown: from the first shift to the last of the week (past midnight too), at least eight.
    val all = slots.values.flatten()
    var fromHour = all.minOfOrNull { it.from }?.div(60) ?: 8
    var toHour = all.maxOfOrNull { it.to }?.let { (it + 59) / 60 } ?: 24
    if (toHour - fromHour < 8) toHour = fromHour + 8
    fromHour = fromHour.coerceAtLeast(0)
    val hours = toHour - fromHour

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hourColumn = if (phone) 46.dp else 58.dp
        val fit = (maxWidth - hourColumn) / 7
        val slides = fit < DayMin
        val dayWidth = if (slides) DayMin else fit
        val slide = rememberScrollState()
        val todayIndex = days.indexOf(today)
        val dayPx = with(LocalDensity.current) { dayWidth.roundToPx() }
        LaunchedEffect(days.first(), slides) { if (slides && todayIndex > 0) slide.scrollTo(dayPx * todayIndex) }
        val gridHeight = HourHeight * hours

        Row(Modifier.fillMaxWidth()) {
            // The hours stay where they are; on a narrow window only the days slide.
            Column(Modifier.width(hourColumn)) {
                Box(Modifier.fillMaxWidth().height(HeadHeight).drawBehind {
                    drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
                }, Alignment.Center) {
                    Text("W${weekNumber(days.first())}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Kit.Faint, maxLines = 1)
                }
                HourLabels(fromHour, hours, gridHeight)
            }
            Column(Modifier.weight(1f).horizontalScroll(slide)) {
                Row { days.forEach { day -> DayHead(day, today, byDay[day].orEmpty(), now, Modifier.width(dayWidth)) { onDay(day) } } }
                Row {
                    days.forEach { day ->
                        DayColumn(
                            day, today, now, zone, slots[day].orEmpty(), fromHour, hours, dayWidth, canAdd && day >= today,
                            addable, allItems.filter { it.start.localDate(zone) == day && it.status != "CANCELLED" },
                            onDay = { onDay(day) }, onOpen = onOpen, onAdd = { person, start, end -> onAdd(person, day, start, end) }
                        )
                    }
                }
            }
        }
    }
}

/** The ISO week number: the week its Thursday falls in. */
private fun weekNumber(monday: LocalDate): Int = (monday.plus(DatePeriod(days = 3)).dayOfYear - 1) / 7 + 1

@Composable
private fun HourLabels(fromHour: Int, hours: Int, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height)) {
        (0 until hours).forEach { i ->
            Text(
                "${((fromHour + i) % 24).toString().padStart(2, '0')}:00",
                Modifier.align(Alignment.TopEnd).offset(y = HourHeight * i + if (i == 0) 4.dp else (-7).dp).padding(end = 10.dp),
                fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Kit.Muted, maxLines = 1
            )
        }
    }
}

/** A day on top: weekday, date, how many work and their hours (or who's on now); a click opens the day window. */
@Composable
private fun DayHead(day: LocalDate, today: LocalDate, shifts: List<ShiftItem>, now: Instant, modifier: Modifier, onClick: () -> Unit) {
    val isToday = day == today
    val past = day < today
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val kept = shifts.filter { it.status != "CANCELLED" }
    val looks = kept.map { lookOf(it, now) }
    val problems = looks.count { it == ShiftLook.MISSED || it == ShiftLook.NO_CLOCK_IN || it == ShiftLook.LATE }
    val onNow = looks.count { it == ShiftLook.ON_DUTY || it == ShiftLook.ON_BREAK }
    val people = kept.map { it.userId }.distinct().size
    Column(
        modifier.height(HeadHeight).hoverable(hover).clickable(onClick = onClick)
            .background(when { isToday -> TodayTint; hovered -> Color(0xFFF7FAF6); past -> PastTint; else -> Color.White })
            .drawBehind {
                drawLine(GridLine, Offset(0f, 0f), Offset(0f, size.height), 1f)
                drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
                if (isToday) drawRect(Kit.Green, size = Size(size.width, 3.dp.toPx()))
            }
            .padding(start = 12.dp, end = 10.dp, top = 11.dp, bottom = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(day.weekdayShort().uppercase(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.8.sp,
                color = if (isToday) Kit.Green else Kit.Muted, maxLines = 1)
            if (isToday) Text("Today", Modifier.padding(start = 6.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp,
                color = Kit.Green, maxLines = 1)
            Spacer(Modifier.weight(1f))
            if (problems > 0) Box(Modifier.size(7.dp).clip(CircleShape).background(Kit.Danger))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(if (isToday) Kit.Green else Color.Transparent), Alignment.Center) {
                Text("${day.day}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 17.sp,
                    color = when { isToday -> Color.White; past -> Kit.Muted; else -> Kit.Ink })
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(if (people == 0) "Nobody" else "$people working", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp,
                    color = if (people == 0) Kit.Faint else if (past) Kit.Muted else Kit.Ink, maxLines = 1)
                if (onNow > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PulseDot(Kit.Green)
                    Text("$onNow on now", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = Kit.Green, maxLines = 1)
                } else if (people > 0) Text(hoursText(kept.sumOf { shiftMinutes(it) }), fontFamily = Inter(),
                    fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Kit.Muted, maxLines = 1)
            }
        }
    }
}

/** A day on the clock: hour lines, its shift cards at their times, and today's red line at the moment now. */
@Composable
private fun DayColumn(
    day: LocalDate, today: LocalDate, now: Instant, zone: TimeZone, slots: List<Slot>, fromHour: Int, hours: Int, width: Dp, canAdd: Boolean,
    addable: List<ShiftStaff>, dayItems: List<ShiftItem>, onDay: () -> Unit, onOpen: (ShiftItem) -> Unit, onAdd: (ShiftStaff, LocalTime, LocalTime) -> Unit
) {
    val isToday = day == today
    val past = day < today
    val nowMinute = (now - day.atStartOfDayIn(zone)).inWholeMinutes.toInt() - fromHour * 60
    // Who already works that day, and when (shown in the + lists), and who is at another branch then.
    val busyAt = dayItems.groupBy { it.userId }.mapValues { (_, s) -> s.joinToString(", ") { "${it.start.clock(zone)}–${(it.scheduledEnd ?: it.endedAt).clock(zone)}" } }
    val elsewhere = if (ShiftMock.on) ShiftMock.busyElsewhere(day, today) else emptyMap()
    Box(
        Modifier.width(width).height(HourHeight * hours)
            .background(when { isToday -> TodayTint; past -> PastTint; else -> Color.White })
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDay)
            .drawWithContent {
                val hour = HourHeight.toPx()
                for (i in 1 until hours) drawLine(GridLine, Offset(0f, hour * i), Offset(size.width, hour * i), 1f)
                drawLine(GridLine, Offset(0f, 0f), Offset(0f, size.height), 1f)
                if (isToday) {
                    val s = 1.5.dp.toPx()
                    drawLine(Kit.Green.copy(alpha = 0.5f), Offset(s / 2, 0f), Offset(s / 2, size.height), s)
                    drawLine(Kit.Green.copy(alpha = 0.5f), Offset(size.width - s / 2, 0f), Offset(size.width - s / 2, size.height), s)
                }
                drawContent()
                if (isToday && nowMinute in 0..(hours * 60)) {
                    val y = hour * nowMinute / 60f
                    drawLine(Kit.Danger, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                    drawCircle(Kit.Danger, 5.dp.toPx(), Offset(5.dp.toPx(), y))
                }
            }
    ) {
        val inner = width - 8.dp
        slots.forEach { slot ->
            val laneWidth = (inner - 4.dp * (slot.lanes - 1)) / slot.lanes
            val top = HourHeight * ((slot.from - fromHour * 60) / 60f)
            val tall = (HourHeight * ((slot.to - slot.from) / 60f) - 3.dp).coerceAtLeast(40.dp)
            val ended = past || (isToday && slot.to - fromHour * 60 <= nowMinute)
            ShiftCard(
                slot, now, Modifier.offset(x = 4.dp + (laneWidth + 4.dp) * slot.lane, y = top + 1.dp).width(laneWidth).height(tall),
                laneWidth, tall, faded = past, canAdd = canAdd && !ended,
                people = addable.filter { slot.template?.fits(it) ?: true }, busyAt = busyAt, elsewhere = elsewhere,
                onOpen = onOpen, onMore = onDay, onAdd = { onAdd(it, slot.start, slot.end) }
            )
        }
    }
}

/** What a person on a shift is right now, as a small mark at the end of their line (nothing while just planned). */
private fun markOf(item: ShiftItem, look: ShiftLook): Pair<ImageVector, Color>? {
    val fact = item.facts()?.let { factPillsOf(it, short = true).firstOrNull() }
    return when (look) {
        ShiftLook.ON_DUTY -> null
        ShiftLook.ON_BREAK -> Icons.Outlined.Coffee to Kit.Amber
        ShiftLook.LATE -> Icons.Outlined.HourglassTop to Kit.Amber
        ShiftLook.NO_CLOCK_IN -> Icons.Outlined.ReportProblem to Kit.Danger
        ShiftLook.MISSED -> Icons.Outlined.PersonOff to Kit.Danger
        ShiftLook.CANCELLED -> Icons.Outlined.EventBusy to Kit.Faint
        else -> fact?.let { it.third to it.second }
    }
}

/**
 * A shift on the week, in the colour of its part of the day: its name and hours, who works it (a click opens their shift), and
 * + Add for another person. When the card is too short for everyone, "+N more" opens the day window.
 */
@Composable
private fun ShiftCard(
    slot: Slot, now: Instant, modifier: Modifier, width: Dp, height: Dp, faded: Boolean, canAdd: Boolean,
    people: List<ShiftStaff>, busyAt: Map<String, String>, elsewhere: Map<String, String>,
    onOpen: (ShiftItem) -> Unit, onMore: () -> Unit, onAdd: (ShiftStaff) -> Unit
) {
    val part = dayPartOf(slot.start)
    val color = dayPartColor(part)
    val empty = slot.items.isEmpty()
    val narrow = width < 112.dp
    val tiny = width < 70.dp
    val shape = RoundedCornerShape(10.dp)
    val title = slot.template?.name ?: part.label
    val times = "${slot.start.hhmm()}–${slot.end.hhmm()}"
    var picking by remember { mutableStateOf(false) }
    // What fits: the head (name + hours), then a line per person, then + Add.
    val head = if (height < 64.dp) 26.dp else 40.dp
    val addRoom = if (canAdd) 26.dp else 0.dp
    val room = ((height - head - addRoom - 8.dp) / PersonHeight).toInt().coerceAtLeast(0)
    val shown = if (slot.items.size <= room) slot.items else slot.items.take((room - 1).coerceAtLeast(0))
    val more = slot.items.size - shown.size
    Box(modifier.alpha(if (faded) 0.62f else 1f)) {
        Column(
            Modifier.fillMaxSize().clip(shape)
                .background(Color.White)
                .background(color.copy(alpha = if (empty) 0.03f else 0.08f))
                .then(
                    if (empty) Modifier.drawBehind {
                        drawRoundRect(color.copy(alpha = 0.55f), cornerRadius = CornerRadius(10.dp.toPx()),
                            style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                    } else Modifier.border(1.dp, color.copy(alpha = 0.28f), shape).drawBehind {
                        drawRect(color, size = Size(3.dp.toPx(), size.height))
                    }
                )
                .padding(start = if (empty) 8.dp else 10.dp, end = 5.dp, top = 6.dp, bottom = 3.dp)
        ) {
            // Name and hours.
            Row(Modifier.fillMaxWidth().height(head - 6.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!tiny) Icon(dayPartIcon(part), null, Modifier.size(13.dp), tint = color)
                        Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (head > 30.dp) Text(times, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 10.5.sp, color = Kit.Muted, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                if (!empty && !narrow) Text("${slot.items.size}", Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 1.dp), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = color, maxLines = 1)
            }
            // Who works it.
            if (empty) {
                if (room > 0) Text("Nobody yet", Modifier.padding(top = 2.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp, color = Kit.Amber, maxLines = 1)
            } else shown.forEach { item -> PersonLine(item, now, narrow, tiny) { onOpen(item) } }
            if (more > 0) Text("+$more more", Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onMore).padding(horizontal = 4.dp, vertical = 4.dp),
                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Muted, maxLines = 1)
            Spacer(Modifier.weight(1f))
            if (canAdd) Box {
                AddLine(tiny) { picking = true }
                AddPersonMenu(picking, { picking = false }, "Add to $title · $times", people, slot.items.mapTo(HashSet()) { it.userId }, busyAt, elsewhere) {
                    picking = false; onAdd(it)
                }
            }
        }
    }
}

/** Someone on a shift: face, name and what it is now. */
@Composable
private fun PersonLine(item: ShiftItem, now: Instant, narrow: Boolean, tiny: Boolean, onClick: () -> Unit) {
    val look = lookOf(item, now)
    val mark = markOf(item, look)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(PersonHeight).clip(RoundedCornerShape(6.dp)).background(if (hovered) Color.White else Color.Transparent)
            .hoverable(hover).clickable(onClick = onClick).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(20.dp)) {
            ShiftAvatar(item.userName, 20.dp)
            if (look == ShiftLook.ON_DUTY) Box(Modifier.align(Alignment.BottomEnd).size(8.dp).clip(CircleShape).background(Color.White).padding(1.5.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(Kit.Green))
            }
        }
        if (!tiny) Text(if (narrow) item.userName.substringBefore(' ') else item.userName, Modifier.weight(1f), fontFamily = Inter(),
            fontWeight = if (hovered) FontWeight.SemiBold else FontWeight.Medium, fontSize = 11.5.sp,
            color = if (look == ShiftLook.CANCELLED) Kit.Faint else Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (look == ShiftLook.ON_DUTY && !tiny) PulseDot(Kit.Green)
        else if (mark != null && !tiny) Icon(mark.first, null, Modifier.size(13.dp), tint = mark.second)
    }
}

/** "+ Add" at a card's foot. */
@Composable
private fun AddLine(tiny: Boolean, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.height(22.dp).clip(RoundedCornerShape(6.dp)).background(if (hovered) Kit.Green.copy(alpha = 0.12f) else Color.Transparent)
            .hoverable(hover).clickable(onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(Icons.Outlined.Add, "Add someone", Modifier.size(15.dp), tint = Kit.Green)
        if (!tiny) Text("Add", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Kit.Green, maxLines = 1)
    }
}
