@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import com.saporini.mobile_desktop.core.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.EdgeScrollbar
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.core.ui.isPhoneWindow
import kotlinx.datetime.*
import kotlin.time.Instant

// The month calendar, in the Admin Hub and (read-only) in POS → My shift → Team.

// The lines between days (user, 2026-12-09: "the border of the calendar, make it more obvious"): a clear grey-green, 1 dp.
private val Line = Color(0xFFE6E9E3)
private val PastTint = Color(0xFFFBFBFA)
/** Today's words on its green (the week's shift on now, `LiveBrush`): white, softer white, and a light red for a problem. */
private val OnLiveSoft = Color.White.copy(alpha = 0.78f)
private val OnLiveFaint = Color.White.copy(alpha = 0.6f)
private val OnLiveProblem = Color(0xFFFFBDB3)

@Composable
internal fun MonthOverview(
    anchor: LocalDate, days: List<LocalDate>, items: List<ShiftItem>, zone: TimeZone, today: LocalDate, now: Instant,
    canAdd: Boolean, onDay: (LocalDate) -> Unit, onTodayRow: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = {},
    // The day the ‹ › arrows are on, framed in green when it isn't today (today keeps its own green).
    focus: LocalDate? = null,
    // Each person's team (Managers, Kitchen, Waiters…) for the day's team box; empty = no box.
    teams: Map<String, StaffGroup> = emptyMap()
) {
    // A day's cell gets narrow on tablets (about 80 dp at 600 wide), so it shows less there: see CellRoom.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val room = when {
        maxWidth / 7 >= 165.dp -> CellRoom.FULL
        maxWidth / 7 >= 118.dp -> CellRoom.MEDIUM
        else -> CellRoom.SMALL
    }
    val byDay = days.associateWith { day -> items.filter { it.start.localDate(zone) == day && it.status != "CANCELLED" }.sortedBy { it.start } }
    // The team box (user, 2026-12-09: "a box that shows Managers 2, Waiters 2, with their icon; the box can be a little bigger"):
    // names beside the counts when a day has the room (two columns), else the team's icon and its count only. Every week row grows
    // by the box of the month's busiest day, so the rows stay one height.
    // Always with the team's name (user, 2026-12-09: "make it read Waiter…"): two a line when a day has the room, else one.
    // Two teams a line (user, 2026-12-09: "you can put two in a row"): the name and the count side by side when a column has the
    // room (about 96 dp), else the count under the name; one a line only on the narrowest days (phones).
    val cell = maxWidth / 7
    val column = (cell - 36.dp) / 2
    val perRow = if (column >= 58.dp) 2 else 1
    val stacked = perRow == 2 && column < 96.dp
    val line = if (stacked) TeamLineStacked else TeamLine
    val teamsByDay = if (teams.isEmpty() || room == CellRoom.SMALL) emptyMap() else byDay.mapValues { (_, list) -> teamCounts(list, teams) }
    val boxRows = days.filter { it.month == anchor.month }.maxOfOrNull { d -> teamsByDay[d].orEmpty().let { (it.size + perRow - 1) / perRow } } ?: 0
    // As tall as a day needs and no taller (user, 2026-12-09: "why does it have so much space down?"): padding, the date, the
    // faces (FaceSize) and the parts of the day, with a little slack; narrow days also put the count under the date.
    val base = if (room == CellRoom.SMALL) 146.dp else 20.dp + 28.dp + 7.dp + FaceSize + 7.dp + 22.dp + 6.dp
    val rowHeight = base + if (boxRows > 0) line * boxRows + TeamGap * (boxRows - 1) + 10.dp + 7.dp else 0.dp
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(36.dp).background(Color.White), verticalAlignment = Alignment.CenterVertically) {
            val todayColumn = if (today in days) today.dayOfWeek.ordinal else -1
            listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").forEachIndexed { index, name ->
                Text(if (room == CellRoom.SMALL) name.take(3) else name, Modifier.weight(1f).padding(start = if (room == CellRoom.SMALL) 8.dp else 12.dp),
                    fontFamily = Inter(), fontWeight = if (index == todayColumn) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 12.sp, color = if (index == todayColumn) Kit.Green else Kit.Muted, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        // The page scrolls, so every week gets a roomy row. Each day shows who works (faces), parts of the day and hours;
        // the names and times are one click away in the day panel (the user preferred this lighter look).
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().height(rowHeight).then(if (today in week) Modifier.onGloballyPositioned(onTodayRow) else Modifier)) {
                week.forEach { day ->
                    MonthCell(Modifier.weight(1f).fillMaxHeight(), day, anchor, today, byDay.getValue(day), zone, now, canAdd && day >= today, room, day == focus && day != today,
                        teamsByDay[day].orEmpty(), perRow, stacked) { onDay(day) }
                }
            }
        }
    }
    }
}

/**
 * How much a month cell can show. FULL: everything. MEDIUM (a 1024 tablet): no "Today" word (the green circle and frame
 * say it) and no hours. SMALL (600–800 wide): short weekday names, the count under the date, two faces and plain part counts.
 */
private enum class CellRoom { FULL, MEDIUM, SMALL }

@Composable
private fun MonthCell(
    modifier: Modifier, day: LocalDate, anchor: LocalDate, today: LocalDate, shifts: List<ShiftItem>, zone: TimeZone, now: Instant, canAdd: Boolean,
    room: CellRoom, picked: Boolean, teams: List<Pair<StaffGroup, Int>>, perRow: Int, stacked: Boolean, onClick: () -> Unit
) {
    val small = room == CellRoom.SMALL
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val inMonth = day.month == anchor.month
    val isToday = day == today
    val people = shifts.map { it.userName }.distinct()
    val looks = shifts.map { lookOf(it, now) }
    val problems = looks.count { it == ShiftLook.MISSED || it == ShiftLook.NO_CLOCK_IN || it == ShiftLook.LATE }
    val onNow = looks.count { it == ShiftLook.ON_DUTY || it == ShiftLook.ON_BREAK }
    // A holiday or an event night (user, 2026-12-09: "I want to know if that day is a special event"): its tag beside the date and
    // a soft light of its colour from the top of the day (not on today's green).
    val special = if (inMonth) specialDayOf(day) else null
    // On today only its picture, the name is in the day window (user, 2026-12-09: "here it looks bad"; then, after a line of its
    // own: "I don't like it, just put the logo there, and when I open it I see the event").
    val iconOnly = small || isToday
    // The arrows' day fades in (soft green and a frame) as the one before fades out, so a step is seen moving.
    val frame by androidx.compose.animation.core.animateFloatAsState(if (picked) 1f else 0f,
        androidx.compose.animation.core.tween(if (picked) 300 else 220, delayMillis = if (picked) 60 else 0), label = "picked")
    Column(
        modifier.hoverable(hover).clickable(enabled = inMonth, onClick = onClick)
            // Today is the green of the week's shift on now (user, 2026-12-06: "the current date the same colour as the week's
            // current shift"), its words white; hovering another day shows a light frame.
            .then(if (isToday) Modifier.background(LiveBrush)
                else Modifier.background(androidx.compose.ui.graphics.lerp(when { !inMonth -> Color(0xFFFAFAF8); hovered -> Color(0xFFF9FBF8); else -> Color.White }, TodayCanvas, frame))
                    .specialGlow(special, strength = if (day < today) 0.06f else 0.11f))
            .drawBehind {
                val lw = 1.dp.toPx()
                drawLine(Line, Offset(lw / 2, 0f), Offset(lw / 2, size.height), lw)
                drawLine(Line, Offset(0f, size.height - lw / 2), Offset(size.width, size.height - lw / 2), lw)
                if (isToday && hovered) drawRect(Color.White.copy(alpha = 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                // The day the arrows moved to (user, 2026-12-07: "when I click next it emphasises the next day"): a green frame.
                else if (frame > 0.01f) {
                    val w = 2.dp.toPx()
                    drawRect(Kit.Green.copy(alpha = frame), topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
                else if (hovered && inMonth) drawRect(Kit.Green.copy(alpha = 0.5f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
            .padding(if (small) 7.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (small) 5.dp else 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (small) 26.dp else 28.dp).clip(CircleShape).background(if (isToday) Color.White else Color.Transparent), Alignment.Center) {
                Text("${day.day}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = if (small) 13.sp else 14.sp,
                    color = when { isToday -> Kit.Green; !inMonth -> Kit.Faint; day < today -> Kit.Muted; else -> Kit.Ink })
            }
            if (isToday && room == CellRoom.FULL) Text("Today", Modifier.padding(start = 6.dp), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, maxLines = 1)
            if (problems > 0 && inMonth) {
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (isToday) OnLiveProblem else Kit.Danger))
            }
            // The special day's tag takes the room up to Edit (narrow days: just its dot); today's picture sits right beside Edit
            // (user, 2026-12-09: "make the logo near the edit button").
            Box(Modifier.weight(1f).padding(start = 6.dp, end = if (isToday) 6.dp else 4.dp), contentAlignment = if (isToday) Alignment.CenterEnd else Alignment.CenterStart) {
                if (special != null) SpecialTag(special, iconOnly = iconOnly, onLive = isToday, past = day < today, dot = when { small -> 15.dp; isToday -> 18.dp; else -> 16.dp })
            }
            // Edit at the top right, the count at the bottom (user, 2026-12-09: "switch place with the 9 on"): it opens the day.
            if (inMonth && canAdd && !small) EditDay(onLive = isToday, day = day, onClick = onClick)
        }
        if (small && inMonth && (onNow > 0 || people.isNotEmpty())) CellCount(day, today, onNow, people.size, isToday)
        if (inMonth && shifts.isNotEmpty()) {
            // Days that are done fade back (user rule: "light"), so today and what's coming stand out.
            Column(Modifier.weight(1f).alpha(if (day < today) 0.5f else 1f), verticalArrangement = Arrangement.spacedBy(if (small) 5.dp else 0.dp)) {
                // The teams first, the faces under them (user, 2026-12-09: "these up, and the +14 one down").
                if (teams.isNotEmpty()) TeamBox(teams, perRow, stacked, onLive = isToday)
                // Smaller faces, against the right edge (user, 2026-12-09: "make the +14 circles smaller, put them on the right").
                if (small) {
                    AvatarStack(people, 2, FaceSize)
                    Spacer(Modifier.weight(1f))
                } else {
                    // Low in the day, a little more room above them than below (user, 2026-12-09: "a little more down, so it has a
                    // little more space up than down"): the room left goes above, so a row's faces line up just over the counts.
                    if (teams.isNotEmpty()) Spacer(Modifier.height(FaceGap))
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { AvatarStack(people, 4, FaceSize) }
                    Spacer(Modifier.height(FaceGap))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 5.dp else 4.dp)) {
                    val parts = DayPart.entries.map { part -> part to shifts.count { item -> item.localStart(zone)?.let(::dayPartOf) == part } }.filter { it.second > 0 }
                    parts.forEach { (part, count) -> PartCount(part, count, plain = small, onLive = isToday) }
                    // How many work, where the hours were (user, 2026-12-09: "no need for the hours; 9 on shows all the time").
                    if (!small) {
                        Spacer(Modifier.weight(1f))
                        CellCount(day, today, onNow, people.size, isToday)
                    }
                }
            }
        } else if (inMonth) {
            // A day without shifts says so plainly (user, 2026-10-31: "where it has no data it should say so").
            Column(Modifier.weight(1f).fillMaxWidth().alpha(if (day < today) 0.6f else 1f), verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // A shift runs that day and nobody's on it yet: that's something to do.
                val waiting = canAdd && ShiftTemplates.all.collectAsState().value.runningOn(day).isNotEmpty()
                val tone = when { isToday -> OnLiveFaint; waiting -> Kit.Amber; else -> Kit.Faint }
                Icon(Icons.Outlined.EventBusy, null, Modifier.size(if (small) 16.dp else 18.dp), tint = tone)
                Text(if (waiting) "Nobody yet" else "No shifts", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.sp, color = tone, maxLines = 1)
            }
        }
    }
}

/** One line of the team box (name and count side by side, or the count under the name), and the room between lines. */
private val TeamLine = 20.dp
private val TeamLineStacked = 28.dp
private val TeamGap = 3.dp
private val TeamCountGrey = Color(0xFF5F625E)

/** Who works a day by team: each team and how many people, in rota order (Managers, Kitchen, Waiters, then the rest). */
private fun teamCounts(shifts: List<ShiftItem>, teams: Map<String, StaffGroup>): List<Pair<StaffGroup, Int>> =
    shifts.groupBy { teams[it.userId] ?: staffGroupOf(emptyList()) }
        .map { (group, list) -> group to list.distinctBy { it.userId }.size }
        .sortedWith(compareBy({ it.first.order }, { it.first.label }))

/**
 * The day's teams in a soft box: each team's picture (the role figures of Users and Salary, nothing behind them: user,
 * 2026-12-09 "remove the background of the icons"), its name and how many work, [perRow] a line; [stacked] puts the count under
 * the name where a column is narrow. [onLive] = on today's green, words white.
 */
@Composable
private fun TeamBox(teams: List<Pair<StaffGroup, Int>>, perRow: Int, stacked: Boolean, onLive: Boolean) {
    val line = if (stacked) TeamLineStacked else TeamLine
    val nameInk = if (onLive) OnLiveSoft else Kit.Muted
    // The counts in a soft grey (user, 2026-12-09: black was "too black", team colours "not different colours, just grey"):
    // a little darker than the names so the number still leads; white on today's green.
    fun countInk(look: com.saporini.mobile_desktop.admin.people.ui.RoleLook) = if (onLive) Color.White else TeamCountGrey
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (onLive) Color.White.copy(alpha = 0.16f) else Color(0xFFF5F7F4))
        .padding(horizontal = 5.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(TeamGap)) {
        teams.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(line), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (group, count) ->
                    val look = com.saporini.mobile_desktop.admin.people.ui.roleLookOf(group.key, group.label)
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (stacked) 3.dp else 5.dp)) {
                        // The role pictures at 80% (user, 2026-12-09: "make opacity of that eighty percent, so I see how it looks").
                        Image(org.jetbrains.compose.resources.painterResource(look.image), group.label, Modifier.size(if (stacked) 22.dp else 20.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit, alpha = 0.8f)
                        if (stacked) Column(Modifier.weight(1f)) {
                            Text(group.label, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = (-0.15).sp,
                                color = nameInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 14.sp, color = countInk(look), maxLines = 1)
                        } else {
                            Text(group.label, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.sp,
                                color = nameInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$count", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = countInk(look), maxLines = 1)
                        }
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A month day's Edit: opens the day (who works, their hours); white, a line on plain days, only the pencil (user, 2026-12-09:
 *  "only the icon, no Edit text"). */
@Composable
private fun EditDay(onLive: Boolean, day: LocalDate, onClick: () -> Unit) {
    val word = false
    val shape = RoundedCornerShape(7.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(Modifier.height(24.dp).clip(shape).background(if (hovered && !onLive) Kit.GreenSoft else Color.White)
        .then(if (onLive) Modifier else Modifier.border(1.dp, if (hovered) Kit.Green.copy(alpha = 0.5f) else Kit.Border, shape))
        .hoverable(hover).clickable(onClick = onClick).padding(horizontal = if (word) 8.dp else 5.5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Outlined.Edit, if (word) null else "Edit ${day.shortDay()}", Modifier.size(13.dp), tint = Kit.Green)
        if (word) Text("Edit", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = Kit.Green, maxLines = 1)
    }
}

/** How many work in a day: "N on", or green with a pulse while some are on now; [onLive] = on today's green, so turned round. */
@Composable
private fun CellCount(day: LocalDate, today: LocalDate, onNow: Int, people: Int, onLive: Boolean = false) {
    if (onNow > 0) Row(Modifier.clip(RoundedCornerShape(50)).background(if (onLive) Color.White else Kit.Green).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PulseDot(if (onLive) Kit.Green else Color.White)
        Text("$onNow on", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = if (onLive) Kit.Green else Color.White, maxLines = 1, softWrap = false)
    } else if (people > 0) Text("$people on", Modifier.clip(RoundedCornerShape(50)).background(if (onLive) Color.White.copy(alpha = 0.18f) else Kit.Tint)
        .padding(horizontal = 7.dp, vertical = 2.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp,
        color = when { onLive -> Color.White; day < today -> Kit.Muted; else -> Kit.Ink }, maxLines = 1, softWrap = false)
}

/** A part of the day and how many start then; [plain] (narrow cells) drops the tinted box; [onLive] = a white box on today's green. */
@Composable
private fun PartCount(part: DayPart, count: Int, plain: Boolean = false, onLive: Boolean = false) {
    val color = dayPartColor(part)
    val box = when { onLive && !plain -> Color.White.copy(alpha = 0.92f); plain -> Color.Transparent; else -> color.copy(alpha = 0.12f) }
    val ink = if (onLive && plain) Color.White else color
    Row(Modifier.clip(RoundedCornerShape(6.dp)).background(box)
        .padding(horizontal = if (plain) 0.dp else 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(dayPartIcon(part), part.label, Modifier.size(12.dp), tint = ink)
        Text("$count", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = ink)
    }
}

/** The month day's faces: 21 dp (user, 2026-12-09: 30 → 24 "make them smaller", then "a little smaller"). */
private val FaceSize = 21.dp

/** The least room above and below the month day's faces. */
private val FaceGap = 9.dp

/** Overlapping avatars of up to [max] people, then "+N". */
@Composable
internal fun AvatarStack(names: List<String>, max: Int, size: Dp) {
    val shown = names.take(max)
    val extra = names.size - shown.size
    val step = size * 0.7f
    val count = shown.size + if (extra > 0) 1 else 0
    Box(Modifier.width(if (count == 0) 0.dp else size + step * (count - 1)).height(size)) {
        shown.forEachIndexed { i, name ->
            Box(Modifier.offset(x = step * i).size(size).clip(CircleShape).background(Color.White).padding(1.5.dp)) { ShiftAvatar(name, size - 3.dp) }
        }
        if (extra > 0) {
            Box(Modifier.offset(x = step * shown.size).size(size).clip(CircleShape).background(Color.White).padding(1.5.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(Kit.Tint), Alignment.Center) {
                    Text("+$extra", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp, color = Kit.Muted)
                }
            }
        }
    }
}

/** What a shift is right now, as a small pill (a pulsing dot while on duty). */
@Composable
internal fun LookPill(look: ShiftLook) {
    val color = if (look == ShiftLook.ON_DUTY) Kit.Green else paletteOf(look).detail
    Row(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (look == ShiftLook.ON_DUTY) PulseDot(color) else Icon(iconOf(look), null, Modifier.size(11.dp), tint = color)
        Text(look.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = color, maxLines = 1)
    }
}

// ---------- Small pieces ----------

@Composable
internal fun SoftCount(count: Int) {
    Text("$count", Modifier.clip(RoundedCornerShape(50)).background(Kit.Tint).padding(horizontal = 7.dp, vertical = 1.dp),
        fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Muted)
}

@Composable
internal fun PulseDot(color: Color) {
    val pulse = rememberInfiniteTransition(label = "on-duty")
    val alpha = pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "on-duty-alpha")
    // Read only while drawing: the pulse never recomposes or lays out the page around it, so scrolling stays smooth.
    Box(Modifier.size(6.dp).graphicsLayer { this.alpha = alpha.value }.clip(CircleShape).background(color))
}

/** Worked minutes for a shift that started, otherwise its planned length. */
internal fun shiftMinutes(item: ShiftItem) = if (item.status == "CLOSED" || item.status == "OPEN" || item.status == "ON_BREAK") item.workedMinutes else item.plannedMinutes()
