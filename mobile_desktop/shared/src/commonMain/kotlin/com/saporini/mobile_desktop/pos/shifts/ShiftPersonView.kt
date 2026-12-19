package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.ScrollbarGap
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import kotlin.time.Instant

// Admin Hub → Shifts → By person (user, 2026-12-03: "add another one which is by person, which shows the users on the left"):
// the week as a rota. Everyone down the left, grouped by team, with their hours that week; the seven days across, each person's
// shifts in their row. A shift opens its details, a day's heading opens the day window, and an empty day to come offers the
// usual shifts that person can work. The names stay where they are and only the days slide, like the week.

private val PeopleWidth = 236.dp
private val PhonePeopleWidth = 132.dp
private val MinDay = 176.dp
private val PhoneMinDay = 120.dp
private val ChipHeight = 44.dp
private val ChipGap = 6.dp
private val CellPad = 8.dp
private val GroupRowHeight = 30.dp
private val FootHeight = 52.dp

private val Line = Color(0xFFE4E4E7)
private val Ink = Color(0xFF18181B)
private val Muted = Color(0xFF71717A)
private val Faint = Color(0xFFA1A1AA)
private val GroupTint = Color(0xFFF7F8F6)
private val PastBack = Color(0xFFF8F8F7)
private val ChipLine = Color(0xFFE6E6E9)
private val WorkedBack = Color(0xFFF3F4F1)
private val OnGreen = Color(0xFF2F7A3A)
private val LateAmber = Color(0xFFB45309)
private val ProblemRed = Color(0xFFB91C1C)

private class PersonRow(val person: ShiftStaff, val byDay: Map<LocalDate, List<ShiftItem>>) {
    val height: Dp get() {
        val most = byDay.values.maxOfOrNull { it.size } ?: 0
        return if (most <= 1) CellPad * 2 + ChipHeight + 4.dp else CellPad * 2 + ChipHeight * most + ChipGap * (most - 1)
    }
}

/**
 * The week by person. [people] are the rows (already filtered and in rota order), [items] the shifts the filters leave,
 * [roster] who can be put on a shift here.
 */
@Composable
internal fun PersonWeek(
    days: List<LocalDate>, people: List<ShiftStaff>, items: List<ShiftItem>, roster: Set<String>, zone: TimeZone, today: LocalDate, now: Instant,
    canAdd: Boolean, phone: Boolean, onDay: ((LocalDate) -> Unit)?, onOpen: (ShiftItem) -> Unit,
    // The pencil on a shift: change a planned shift's hours, fix the worked hours of one that's over (the week's windows).
    onEdit: (ShiftItem) -> Unit = {}, onFix: (ShiftItem) -> Unit = {},
    // The page's scrolling, so the sideways bar stays at the window's bottom edge.
    page: PageScroll? = null,
    // The day the ‹ › arrows are on: its column carries the green (today's until they move).
    focus: LocalDate = today,
    // Goes up when a week's number is clicked in the small month (see WeekSchedule).
    reveal: Int = 0,
    // Goes up when "Current" is clicked in the small month: back to today's column and the top, as when it opens (see WeekSchedule).
    current: Int = 0,
    // A day's heading clicked: the calendar moves to that day, as the ‹ › arrows do (user, 2026-12-09: "if I click 10 up there,
    // it moves the same way as the arrow"). Without it the heading opens the day window ([onDay]).
    onPickDay: ((LocalDate) -> Unit)? = null,
    onAdd: (ShiftStaff, LocalDate, LocalTime, LocalTime) -> Unit
) {
    val templates by ShiftTemplates.all.collectAsState()
    val inWeek = items.filter { it.start.localDate(zone) in days }
    val byPerson = inWeek.groupBy { it.userId }
    val rows = people.map { p ->
        PersonRow(p, days.associateWith { d -> byPerson[p.id].orEmpty().filter { it.start.localDate(zone) == d }.sortedBy { it.start } })
    }
    val groups = rows.groupBy { staffGroupOf(it.person.roles) }.toList().sortedBy { it.first.order }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val left = if (phone) PhonePeopleWidth else PeopleWidth
        val gutter = if (phone) 6.dp else DayGutterWidth
        val fit = (maxWidth - left - gutter * 6) / 7
        val dayWidth = maxOf(fit, if (phone) PhoneMinDay else MinDay)
        // One sideways scroll for the headings, every row and the totals, so the days stay lined up.
        val density = LocalDensity.current
        // A week the arrows stepped into (on a day that isn't today) opens with that day in view, like the week on the clock.
        val awayFromToday = focus in days && focus != today
        val startAt = if (!awayFromToday) 0 else {
            val from = (dayWidth + gutter) * days.indexOf(focus)
            with(density) { (from + dayWidth - (maxWidth - left)).coerceIn(0.dp, from).roundToPx() }
        }
        val slide = rememberScrollState(startAt)
        val lastCurrent = remember { intArrayOf(current) }
        LaunchedEffect(days.first(), current) {
            // Opening glides to today: its column first, like the week. "Current" does it again, the page back up too.
            val asked = current != lastCurrent[0]
            lastCurrent[0] = current
            val before = days.takeWhile { it < today }.size
            if (today in days && (before > 0 || asked) && !awayFromToday) {
                kotlinx.coroutines.delay(if (asked) 60 else 120)
                val ease = androidx.compose.animation.core.tween<Float>(650, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                kotlinx.coroutines.coroutineScope {
                    launch { slide.animateScrollTo(with(density) { ((dayWidth + gutter) * before).roundToPx() }, ease) }
                    if (asked && page != null) launch { page.state.animateScrollTo(0, ease) }
                }
            }
        }
        // A day the arrows move to slides into view when it's off to the side.
        val lastFocus = remember { arrayOf<Any>(focus, reveal) }
        LaunchedEffect(focus, days.first(), reveal) {
            val i = days.indexOf(focus)
            if (i < 0 || (lastFocus[0] == focus && lastFocus[1] == reveal)) return@LaunchedEffect
            lastFocus[0] = focus; lastFocus[1] = reveal
            val from = with(density) { ((dayWidth + gutter) * i).roundToPx() }
            val to = from + with(density) { dayWidth.roundToPx() }
            val shown = slide.value until slide.value + slide.viewportSize
            if (from < shown.first) slide.animateScrollTo(from, androidx.compose.animation.core.tween(380))
            else if (to > shown.last + 1) slide.animateScrollTo((to - slide.viewportSize).coerceAtLeast(0), androidx.compose.animation.core.tween(380))
        }

        Column(Modifier.fillMaxWidth()) {
            // The headings: the week and how many people on the left, the days across.
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.width(left).height(WeekHeadHeight).drawBehind {
                    drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
                }.padding(horizontal = if (phone) 10.dp else 16.dp), Alignment.CenterStart) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("W${weekNumber(days.first())}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.5.sp, letterSpacing = 0.6.sp,
                            color = Kit.Faint, maxLines = 1)
                        Text(if (rows.size == 1) "1 person" else "${rows.size} people", fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, color = Ink, maxLines = 1)
                    }
                }
                Row(Modifier.weight(1f).horizontalScroll(slide)) {
                    days.forEachIndexed { i, day ->
                        if (i > 0) DayGutter(gutter, WeekHeadHeight, underline = true)
                        DayHead(day, today, inWeek.filter { it.start.localDate(zone) == day }, now, Modifier.width(dayWidth), todayTag = false, focus = focus,
                            onClick = (onPickDay ?: onDay)?.let { open -> { open(day) } })
                    }
                }
            }
            if (rows.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(220.dp), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(28.dp), tint = Kit.Faint)
                        Text("Nobody this week", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Ink)
                        Text("Change the filters or plan shifts.", fontFamily = Inter(), fontSize = 12.5.sp, color = Muted)
                    }
                }
            }
            groups.forEach { (group, members) ->
                GroupLine(group, members, phone)
                members.forEach { row ->
                    Row(Modifier.fillMaxWidth().height(row.height).drawBehind {
                        drawLine(Line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
                    }) {
                        PersonCell(row, left, phone)
                        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(slide)) {
                            days.forEachIndexed { i, day ->
                                if (i > 0) DayGutter(gutter, row.height)
                                DayCell(
                                    row.person, day, row.byDay.getValue(day), dayWidth, row.height, today, focus, now, zone, templates,
                                    canAdd = canAdd && day >= today && row.person.id in roster, canChange = canAdd && day >= today,
                                    onDay = onDay?.let { open -> { open(day) } }, onOpen = onOpen, onEdit = onEdit, onFix = onFix,
                                    onAdd = { s, e -> onAdd(row.person, day, s, e) }
                                )
                            }
                        }
                    }
                }
            }
            if (rows.isNotEmpty()) Totals(days, inWeek, zone, left, dayWidth, gutter, today, phone, slide)
            DaysScrollbar(slide, page)
        }
    }
}

/** A team's heading across the whole width: its colour dot, name and how many people. */
@Composable
private fun GroupLine(group: StaffGroup, members: List<PersonRow>, phone: Boolean) {
    val minutes = members.sumOf { r -> r.byDay.values.sumOf { list -> list.filter { it.status != "CANCELLED" }.sumOf { shiftMinutes(it) } } }
    Row(
        Modifier.fillMaxWidth().height(GroupRowHeight).background(GroupTint).drawBehind {
            drawLine(Line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
        }.padding(horizontal = if (phone) 10.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(groupColor(group)))
        Text(group.label, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Ink, maxLines = 1)
        Text("${members.size}", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Faint, maxLines = 1)
        if (!phone && minutes > 0) Text(hoursText(minutes), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.5.sp, color = Muted, maxLines = 1)
    }
}

/** On the left: the face, the name, the role and their hours that week. */
@Composable
private fun PersonCell(row: PersonRow, width: Dp, phone: Boolean) {
    val kept = row.byDay.values.flatten().filter { it.status != "CANCELLED" }
    val minutes = kept.sumOf { shiftMinutes(it) }
    val role = row.person.roles.firstOrNull() ?: "Team"
    Row(
        Modifier.width(width).fillMaxHeight().background(Color.White).padding(horizontal = if (phone) 10.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 11.dp)
    ) {
        ShiftAvatar(row.person.name, if (phone) 26.dp else 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (phone) shortName(row.person.name) else row.person.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    phone -> if (minutes > 0) hoursText(minutes) else "—"
                    kept.isEmpty() -> role
                    else -> "$role · ${hoursText(minutes)}"
                },
                fontFamily = Inter(), fontSize = 11.5.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A phone's name: the first name and the surname's initial ("Demo M."), so two people with one first name stay apart. */
private fun shortName(name: String): String {
    val parts = name.trim().split(Regex("\\s+"))
    return if (parts.size > 1) "${parts[0]} ${parts[1].first()}." else name
}

/** One person on one day: their shifts as small blocks, or (a day to come) an add button on hover. */
@Composable
private fun DayCell(
    person: ShiftStaff, day: LocalDate, shifts: List<ShiftItem>, width: Dp, height: Dp, today: LocalDate, focus: LocalDate, now: Instant, zone: TimeZone,
    templates: List<ShiftTemplate>, canAdd: Boolean, canChange: Boolean, onDay: (() -> Unit)?, onOpen: (ShiftItem) -> Unit,
    onEdit: (ShiftItem) -> Unit, onFix: (ShiftItem) -> Unit, onAdd: (LocalTime, LocalTime) -> Unit
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val past = day < today
    Box(
        Modifier.width(width).height(height).background(lerp(if (past) PastBack else Color.White, TodayCanvas, focusGlow(day, focus).share)).hoverable(hover)
            .padding(horizontal = CellPad, vertical = CellPad)
    ) {
        // A day before today is a record: faded, nothing to add.
        if (shifts.isNotEmpty()) Column(Modifier.graphicsLayer { alpha = if (past) 0.62f else 1f }, verticalArrangement = Arrangement.spacedBy(ChipGap)) {
            // The pencil needs room beside the hours: narrow days (phones) open the shift with a tap and change it there.
            shifts.forEach { item -> ShiftChip(item, person, zone, now, templates, past, canChange && width >= 160.dp, { onOpen(item) }, onEdit, onFix) }
        } else if (canAdd) AddSlot(person, day, templates, shown = hovered || ScrollbarGap == 0.dp, onDay = onDay, onAdd = onAdd)
    }
}

/** What a chip's second line says: its words, the small icon before them (or a pulsing dot), their colour. */
private class ChipWords(val text: String, val icon: ImageVector?, val color: Color, val iconTint: Color = color, val pulse: Boolean = false)

/**
 * A shift in someone's row (user, 2026-12-07: "this I don't like, make it look better, make like an edit icon"). A white chip
 * with its hours and, under them, the shift's own icon and name. The shift running now is the page's green, as the week's
 * current shift and the month's today; a problem (late, no clock-in, missed, on a break) gets only a thin edge and its word in
 * its colour, never a whole tinted box. A shift that can still be changed has a pencil at its end (Change hours; one already
 * over today: Fix worked hours), faint until pointed at; the rest of the chip opens the shift. Days before today change nothing.
 */
@Composable
private fun ShiftChip(
    item: ShiftItem, person: ShiftStaff, zone: TimeZone, now: Instant, templates: List<ShiftTemplate>, past: Boolean, canChange: Boolean,
    onClick: () -> Unit, onEdit: (ShiftItem) -> Unit, onFix: (ShiftItem) -> Unit
) {
    val look = lookOf(item, now)
    val startAt = item.start?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val endAt = (item.scheduledEnd ?: item.endedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val start = startAt?.toLocalDateTime(zone)?.time
    val end = endAt?.toLocalDateTime(zone)?.time
    val template = start?.let { s -> templates.firstOrNull { it.start == s && it.fits(person) } }
    val name = template?.name ?: start?.let { dayPartOf(it).label } ?: "Shift"
    val picture = template?.picture ?: start?.let { dayPartIcon(dayPartOf(it)) } ?: Icons.Outlined.Schedule
    val tone = start?.let { dayPartColor(dayPartOf(it)) } ?: Muted
    val live = look == ShiftLook.ON_DUTY
    val words = when (look) {
        ShiftLook.ON_DUTY -> ChipWords("On now", null, Color.White.copy(alpha = 0.9f), pulse = true)
        ShiftLook.ON_BREAK -> ChipWords("On a break", Icons.Outlined.Coffee, LateAmber)
        ShiftLook.LATE -> ChipWords("Not in yet", Icons.Outlined.HourglassTop, LateAmber)
        ShiftLook.NO_CLOCK_IN -> ChipWords("No clock-in", Icons.Outlined.ReportProblem, ProblemRed)
        ShiftLook.MISSED -> ChipWords("Missed", Icons.Outlined.PersonOff, ProblemRed)
        ShiftLook.CANCELLED -> ChipWords("Cancelled", Icons.Outlined.EventBusy, Faint)
        ShiftLook.WORKED -> ChipWords("$name · ${hoursText(item.workedMinutes)}", Icons.Outlined.TaskAlt, Muted, iconTint = OnGreen.copy(alpha = 0.75f))
        ShiftLook.PLANNED -> ChipWords(name, picture, Muted, iconTint = tone)
    }
    val edge = when (look) {
        ShiftLook.ON_BREAK, ShiftLook.LATE -> LateAmber
        ShiftLook.NO_CLOCK_IN, ShiftLook.MISSED -> ProblemRed
        else -> null
    }
    // The same rules as the week's rows: a planned shift's hours can change, one that's over has its worked hours fixed.
    val facts = item.facts()
    val ended = item.scheduledEnd?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { it < now } == true
    val canEdit = canChange && item.status == "SCHEDULED" && look == ShiftLook.PLANNED
    val canFix = canChange && facts?.notWorked != true &&
        (item.status == "CLOSED" || item.status == "MISSED" || (item.status == "SCHEDULED" && ended) || facts?.forgotClockOut == true)
    val first = item.userName.substringBefore(' ')

    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val shape = RoundedCornerShape(10.dp)
    val border = when {
        live -> null
        look == ShiftLook.WORKED -> if (hovered) Line else null
        hovered -> Kit.Green.copy(alpha = 0.5f)
        else -> ChipLine
    }
    Box(
        Modifier.fillMaxWidth().height(ChipHeight).clip(shape)
            .then(if (live) Modifier.background(LiveBrush) else Modifier.background(if (look == ShiftLook.WORKED) WorkedBack else Color.White))
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .hoverable(hover).clickable(onClick = onClick)
    ) {
        // A problem's mark: a short rounded bar inside the chip's left side.
        if (edge != null) Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp, top = 9.dp, bottom = 9.dp).width(3.dp).fillMaxHeight()
            .clip(RoundedCornerShape(2.dp)).background(edge))
        Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (start != null && end != null) "${start.hhmm()} – ${end.hhmm()}" else start?.hhmm() ?: "—",
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, maxLines = 1,
                    color = when { live -> Color.White; look == ShiftLook.CANCELLED -> Faint; look == ShiftLook.WORKED || past -> Muted; else -> Ink },
                    textDecoration = if (look == ShiftLook.CANCELLED) TextDecoration.LineThrough else null
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (words.pulse) PulseDot(Color.White)
                    else if (words.icon != null) Icon(words.icon, null, Modifier.size(12.dp), tint = words.iconTint)
                    Text(words.text, fontFamily = Inter(), fontWeight = if (words.color == Muted) FontWeight.Medium else FontWeight.SemiBold,
                        fontSize = 11.sp, color = words.color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (canEdit) ChipAction(Icons.Outlined.Edit, "Change $first's hours", hovered, live) { onEdit(item) }
            else if (canFix) ChipAction(Icons.Outlined.EditNote, "Fix $first's worked hours", hovered, live) { onFix(item) }
        }
    }
}

/** The pencil at a chip's end: a faint icon, a white button while the chip is pointed at, green under the pointer. */
@Composable
private fun ChipAction(icon: ImageVector, description: String, chipHovered: Boolean, onLive: Boolean, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val boxed = chipHovered || hovered
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(26.dp).clip(shape).background(if (boxed) Color.White else Color.Transparent)
            .border(1.dp, when { hovered -> Kit.Green.copy(alpha = 0.6f); boxed -> Line; else -> Color.Transparent }, shape)
            .hoverable(hover).clickable(onClick = onClick),
        Alignment.Center
    ) {
        Icon(icon, description, Modifier.size(15.dp), tint = when {
            hovered -> Kit.Green
            boxed -> Ink
            onLive -> Color.White.copy(alpha = 0.8f)
            else -> Faint
        })
    }
}

/** An empty day to come: a dashed Add that lists the usual shifts this person can work (that day's first), or opens the day. */
@Composable
private fun AddSlot(person: ShiftStaff, day: LocalDate, templates: List<ShiftTemplate>, shown: Boolean, onDay: (() -> Unit)?, onAdd: (LocalTime, LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var ownHours by remember { mutableStateOf(false) }
    // Without the day window (Admin Hub → Shifts' week), other hours are typed here, for this person.
    if (ownHours) SpecificHoursDialog(day, listOf(person), emptyMap(), emptyMap(), onDismiss = { ownHours = false }, preselected = person.id) { _, start, end ->
        ownHours = false
        onAdd(start, end)
    }
    val fitting = templates.filter { it.fits(person) }.sortedWith(compareBy({ !it.runsOn(day) }, { it.start }))
    Box(Modifier.fillMaxWidth().height(ChipHeight)) {
        if (shown || open) Row(
            Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).drawBehind {
                drawRoundRect(Kit.Green.copy(alpha = 0.5f), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            }.clickable { open = true },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(15.dp), tint = Kit.Green)
            Text("Add", Modifier.padding(start = 4.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
        }
        DropdownMenu(open, { open = false }, offset = DpOffset(0.dp, 4.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp) {
            Text("${person.name.substringBefore(' ')} · ${day.weekdayShort()} ${day.shortDay()}",
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp), fontFamily = Inter(), fontWeight = FontWeight.Bold,
                fontSize = 12.sp, letterSpacing = 0.sp, color = Muted, maxLines = 1)
            fitting.forEach { t ->
                Row(
                    Modifier.widthIn(min = 230.dp).clickable { open = false; onAdd(t.start, t.end) }.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = Kit.Green)
                    Text(t.name, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.sp, color = Ink, maxLines = 1)
                    Text("${t.start.hhmm()} – ${t.end.hhmm()}", fontFamily = Inter(), fontSize = 12.sp, letterSpacing = 0.sp, color = Muted, maxLines = 1)
                }
            }
            if (fitting.isNotEmpty()) Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(Line))
            Row(
                Modifier.widthIn(min = 230.dp).clickable { open = false; if (onDay != null) onDay() else ownHours = true }.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(if (onDay != null) Icons.Outlined.CalendarMonth else Icons.Outlined.MoreTime, null, Modifier.size(16.dp), tint = Muted)
                Text(when {
                    onDay == null -> if (fitting.isEmpty()) "No usual shifts for them: choose the hours" else "Other hours"
                    fitting.isEmpty() -> "No usual shifts for them: open the day"
                    else -> "Other hours: open the day"
                }, fontFamily = Inter(),
                    fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.sp, color = Ink, maxLines = 1)
            }
        }
    }
}

/** Along the bottom: the week's shifts and hours on the left, each day's people and hours under it. */
@Composable
private fun Totals(days: List<LocalDate>, items: List<ShiftItem>, zone: TimeZone, left: Dp, dayWidth: Dp, gutter: Dp, today: LocalDate, phone: Boolean, slide: ScrollState) {
    val kept = items.filter { it.status != "CANCELLED" }
    Row(Modifier.fillMaxWidth().height(FootHeight).background(GroupTint)) {
        Column(Modifier.width(left).fillMaxHeight().padding(horizontal = if (phone) 10.dp else 16.dp), verticalArrangement = Arrangement.Center) {
            Text("This week", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Ink, maxLines = 1)
            Text(if (kept.size == 1) "1 shift · ${hoursText(kept.sumOf { shiftMinutes(it) })}" else "${kept.size} shifts · ${hoursText(kept.sumOf { shiftMinutes(it) })}",
                fontFamily = Inter(), fontSize = 11.5.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(slide)) {
            days.forEachIndexed { i, day ->
                if (i > 0) DayGutter(gutter, FootHeight)
                val dayKept = kept.filter { it.start.localDate(zone) == day }
                val people = dayKept.map { it.userId }.distinct().size
                Column(
                    Modifier.width(dayWidth).fillMaxHeight().alpha(if (day < today) 0.7f else 1f).padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(if (people == 0) "Nobody" else if (people == 1) "1 person" else "$people people", fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp, color = if (people == 0) Faint else Ink, maxLines = 1)
                    if (people > 0) Text(hoursText(dayKept.sumOf { shiftMinutes(it) }), fontFamily = Inter(), fontSize = 11.5.sp, color = Muted, maxLines = 1)
                }
            }
        }
    }
}
