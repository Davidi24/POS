package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.RowAction
import com.saporini.mobile_desktop.core.components.RowActionsMenu
import com.saporini.mobile_desktop.core.components.ScrollColumn
import com.saporini.mobile_desktop.core.components.ScrollbarGap
import com.saporini.mobile_desktop.core.components.fadingEdges
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.*
import mobile_desktop.shared.generated.resources.Res
import mobile_desktop.shared.generated.resources.settings_shifts
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt
import kotlin.time.Instant

// Admin Hub → Shifts → Week (user, 2026-12-02/03: "inside Monday: who works in the morning, who in the afternoon; the hours on the
// left"; "give it a width even if you have to scroll"; then "fill the card, make the card white, no need for colours; a 3D icon of
// the morning; list the users there, make them scrollable; and add some more data"). The hours run down the left, one by one,
// and the days slide sideways. Each shift is a white card at its times: the part of the day's 3D picture, its name and hours, a
// line of figures (people, hours, who's on now), then everyone on it in a list that scrolls inside the card, and Add someone at its
// foot. Someone working their own hours, outside the shifts, gets a card of their own in a lane at the end of the day.

private val GridLine = Color(0xFFE9ECE6)
// The moment now (user, 2026-12-06: "a yellow line that shows what time it is right now, so light it doesn't disturb"): a soft
// line across the week, a little stronger in today's column, and the time as a small tag in the hours column.
private val NowYellow = Color(0xFFF5B700)
private val NowTagFill = Color(0xFFFFF1C2)
private val NowTagInk = Color(0xFF8A6200)
internal val TodayCanvas = Color(0xFFF5FAF2)
/**
 * Between two days a narrow grey strip with a line on each side, from the headings to the bottom (user, 2026-12-03: "make the
 * separation from day to day clearer"), so each day reads as its own column.
 */
internal val DayGutterWidth = 8.dp
internal val GutterFill = Color(0xFFEEF0ED)
internal val GutterLine = Color(0xFFDDE2DA)
/** A day's heading: one slim line (user, 2026-12-03: "why does it take so much there? give the room to the cards"). */
internal val WeekHeadHeight = 50.dp
/** Days before today are records: a grey wash, faded cards, nothing to change. */
private val PastCanvas = Color(0xFFF8F8F7)
private const val PastFade = 0.62f
/**
 * An hour on the clock; labels and lines every hour (user, 2026-12-03: "change the time back to 9, 10 …"; every two hours before),
 * 64 dp each (user, the same day: "make the space of the dates a little bigger"; it was 52).
 */
private val HourHeight = 64.dp
private const val HourStep = 1
/**
 * Every shift card at least as tall as an eight-hour one (user, 2026-12-06: "I like how big the top one is, make the bottom one
 * the same; even if it's only four hours, still a minimum height"): the hours under a shorter shift get more room, so the clock
 * down the side is stretched there.
 */
private const val LeastShiftHours = 8

/** The week's clock: how tall each hour is (shorter shifts stretch theirs) and where a minute sits on it. */
private class TimeAxis(val fromHour: Int, private val heights: List<Dp>) {
    val hours: Int get() = heights.size
    private val tops: List<Dp> = heights.runningFold(0.dp) { sum, h -> sum + h }
    val total: Dp get() = tops.last()
    /** Where hour line [i] (counted from the first hour shown) is. */
    fun top(i: Int): Dp = tops[i.coerceIn(0, heights.size)]
    /** Where [minute] (counted from the first hour shown) is. */
    fun y(minute: Int): Dp {
        val m = minute.coerceIn(0, heights.size * 60)
        val i = m / 60
        return if (i >= heights.size) total else tops[i] + heights[i] * ((m - i * 60) / 60f)
    }
}

/**
 * Starts at an even [HourHeight] an hour; each shift shorter than [LeastShiftHours] on the clock stretches the hours it covers
 * until it's as tall (hours only ever grow, so a shift that was tall enough stays so).
 */
private fun timeAxisOf(fromHour: Int, hours: Int, shifts: List<Pair<Int, Int>>): TimeAxis {
    val heights = MutableList(hours) { HourHeight.value }
    val least = HourHeight.value * LeastShiftHours
    val origin = fromHour * 60
    fun overlap(h: Int, from: Int, to: Int) = (minOf(to, (h + 1) * 60) - maxOf(from, h * 60)).coerceAtLeast(0)
    shifts.distinct().sortedBy { it.second - it.first }.forEach { (start, end) ->
        val from = start - origin
        val to = end - origin
        val tall = (0 until hours).sumOf { h -> (heights[h] * overlap(h, from, to) / 60f).toDouble() }.toFloat()
        if (tall > 0f && tall < least) {
            val grow = least / tall
            (0 until hours).forEach { h -> if (overlap(h, from, to) > 0) heights[h] *= grow }
        }
    }
    return TimeAxis(fromHour, heights.map { it.dp })
}
/** Room around the cards (user, 2026-12-03: "some padding, make it better"): the day's sides, between shifts that meet, above and below. */
private val Pad = 10.dp
/** The first day of the week has no gutter before it, only the hours: its cards get this much more room on the left (user, 2026-12-07). */
private val FirstDayLead = 8.dp
/**
 * The widest a day gets (user, 2026-12-07: "make a maximum width for a day, so if it passes you scroll"): a day that needs more
 * (shifts side by side, people outside the shifts) slides sideways inside itself, faded at the edge where more waits.
 */
private val MaxDayWidth = 360.dp
private val PhoneMaxDayWidth = 300.dp
/** A shift card's width, and the room between two shifts that meet. */
private val CardWidth = 276.dp
private val PhoneCardWidth = 240.dp
/**
 * Day (one day across the card): a shift card grows only up to this (user, 2026-12-10: "it doesn't have to expand that much,
 * what if it's only one shift; make a maximum width"); the room left over stays empty.
 */
private val DayCardMaxWidth = 400.dp
private val CardGap = 10.dp
private val CardTopGap = 4.dp
/**
 * A slim lane at the end of a day for people working outside the shifts (only when there are some; user, 2026-12-03: "it takes so
 * much space; they should take so little, and if I expand it, it opens another form"): each one a narrow card at their hours, with
 * the same room on both sides inside the lane.
 */
private val OwnCardWidth = 46.dp
private val OwnCardGap = 4.dp
private val OwnInset = 6.dp
/** The own-hours card that's happening now gets a tinted background (user, 2026-12-03): green while they're in, amber not in yet. */
private val NowFill = Color(0xFFD8EAD0)
private val LateFill = Color(0xFFFCEBD2)
private val ProblemFill = Color(0xFFFBE4E1)
/**
 * The own-hours cards' frames: each person working their own hours that week a colour of their own (user, 2026-12-03: "not the
 * same colours, all different"), starting with the Team colours of the filters on the left, then more that stay apart.
 */
private val OwnPalette = listOf(
    Kit.Blue, Kit.Purple, Kit.Amber, Color(0xFFBE185D), Color(0xFF4F46E5), Kit.Green, Color(0xFF8B5E3C), Kit.Grey
)
private val OwnGap = 10.dp

/** The cards' quiet greys: white cards, a zinc line, dark words, muted words. Colour only says something (on now, late, a problem). */
private val Line = Color(0xFFE4E4E7)
private val LineHover = Color(0xFFD4D4D8)
private val Ink = Color(0xFF18181B)
private val Muted = Color(0xFF71717A)
private val Faint = Color(0xFFA1A1AA)
private val RowHover = Color(0xFFF4F4F5)
private val LaneTint = Color(0xFFFAFAFA)
private val OnGreen = Color(0xFF2F7A3A)
private val LateAmber = Color(0xFFB45309)
private val ProblemRed = Color(0xFFB91C1C)

/**
 * The shift running now is green (user, 2026-12-03: "the current one with this background", Finance's Next to pay): the same
 * gradient, its words white, its states in light tints so they read on it. The month's today uses it too.
 */
internal val LiveBrush = Brush.linearGradient(listOf(Color(0xFF2F5D2A), Kit.Green, Color(0xFF6E9A5E)))

/**
 * The arrows' green on one day (user, 2026-12-07: "a better animation so I understand the day is changing"). [share] eases from 0
 * to 1 as the day becomes the one the arrows are on (and back as they leave it), the new day a moment after the old one lets go,
 * so the green reads as moving across. Its bar along the top grows from the side the arrows came from and shrinks toward the side
 * they went to ([fromRight]).
 */
internal class FocusGlow(val share: Float, val fromRight: Boolean)

@Composable
internal fun focusGlow(day: LocalDate, focus: LocalDate?): FocusGlow {
    val focused = day == focus
    // [the day the arrows are on, the one before it]: a new cell starts with no "before", so it shows the green at once.
    val seen = remember { arrayOf(focus, focus) }
    if (seen[0] != focus) { seen[1] = seen[0]; seen[0] = focus }
    val share by animateFloatAsState(
        if (focused) 1f else 0f,
        if (focused) tween(320, delayMillis = 80, easing = FastOutSlowInEasing) else tween(260, easing = FastOutSlowInEasing),
        label = "focus"
    )
    val before = seen[1]
    return FocusGlow(share, if (focused) before != null && before > day else focus != null && focus > day)
}

/** The bar along the top of the arrows' day, as wide as its [FocusGlow.share], from the side the green comes from. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.focusBar(glow: FocusGlow, height: Float) {
    if (glow.share <= 0.01f) return
    val w = size.width * glow.share
    drawRect(Kit.Green, topLeft = Offset(if (glow.fromRight) size.width - w else 0f, 0f), size = Size(w, height))
}

/** The colours of a shift card's words and lines: plain on a white card, light on the green of the one running now. */
private class CardInk(
    val live: Boolean, val title: Color, val muted: Color, val faint: Color, val line: Color, val hover: Color,
    val onNow: Color, val late: Color, val problem: Color, val add: Color, val addHover: Color
) {
    /** A state's colour (made for a white card) as this card shows it. */
    fun tone(c: Color): Color = when (c) {
        OnGreen -> onNow
        LateAmber -> late
        ProblemRed -> problem
        Ink -> title
        Muted -> muted
        Faint -> faint
        else -> if (live) title else c
    }
}
private val PlainInk = CardInk(false, Ink, Muted, Faint, Line, RowHover, OnGreen, LateAmber, ProblemRed, Kit.Green, Kit.GreenSoft)
private val LiveInk = CardInk(
    true, Color.White, Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.2f),
    Color.White.copy(alpha = 0.13f), Color(0xFFCDEFBE), Color(0xFFFFDDA3), Color(0xFFFFBDB3), Color.White, Color.White.copy(alpha = 0.12f)
)

/**
 * The shift's 3D picture. For now every shift shows the Shifts picture (a calendar and a clock): Claude's own morning, afternoon
 * and evening pictures were taken out (user, 2026-12-03: "it looks like I'm seeing the weather, not a POS system"). One picture per
 * part of the day comes from Codex, made from the app's own 3D pictures; then this picks by [part] again.
 */
@Suppress("UNUSED_PARAMETER")
private fun pictureOf(part: DayPart): DrawableResource = Res.drawable.settings_shifts

/** The people who start a shift together on a day, at its hours. [ends]: someone who ends at another time (closing at 01:00). */
private class Crew(
    val from: Int, val to: Int, val start: LocalTime, val end: LocalTime, val templates: List<ShiftTemplate>, val items: List<ShiftItem>,
    val ends: Map<String, LocalTime> = emptyMap()
) {
    var lane = 0
    var lanes = 1
    val title: String get() = templates.firstOrNull()?.name ?: dayPartOf(start).label
    /** Who may be added: anyone one of its usual shifts is for (two roles' "Morning" at the same hours share one card). */
    fun fits(person: ShiftStaff) = templates.isEmpty() || templates.any { it.fits(person) }
    fun with(people: List<ShiftItem>) = Crew(from, to, start, end, templates, people, ends)
}

/** Someone working their own hours, not at a shift's start. */
private class Own(val from: Int, val to: Int, val item: ShiftItem) {
    var lane = 0
    var lanes = 1
}

private class DayPlan(val crews: List<Crew>, val own: List<Own>) {
    val crewLanes: Int get() = crews.maxOfOrNull { it.lanes } ?: 1
    val ownLanes: Int get() = own.maxOfOrNull { it.lanes } ?: 0
}

private fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute
private fun timeOf(minute: Int) = LocalTime((minute / 60) % 24, minute % 60)

/** Side by side when they meet, the way a calendar does it: each group of things that touch shares the width in lanes. */
private fun <T> placeInLanes(sorted: List<T>, from: (T) -> Int, to: (T) -> Int, lane: (T, Int) -> Unit, lanes: (T, Int) -> Unit) {
    val cluster = mutableListOf<T>()
    val laneEnds = mutableListOf<Int>()
    var clusterEnd = -1
    fun close() {
        cluster.forEach { lanes(it, laneEnds.size.coerceAtLeast(1)) }
        cluster.clear(); laneEnds.clear()
    }
    sorted.forEach { x ->
        if (cluster.isNotEmpty() && from(x) >= clusterEnd) close()
        val free = laneEnds.indexOfFirst { it <= from(x) }
        lane(x, if (free >= 0) { laneEnds[free] = to(x); free } else { laneEnds += to(x); laneEnds.size - 1 })
        cluster += x
        clusterEnd = maxOf(clusterEnd, to(x))
    }
    close()
}

/**
 * A day's shifts and the people on their own hours. People who start together make a shift (also one person at a usual shift's
 * start); its end is the one most of them have. A clock-in nobody planned joins the shift it falls in. With [planning], usual
 * shifts that run that day and nobody is on yet are added.
 */
private fun planOf(
    day: LocalDate, items: List<ShiftItem>, templates: List<ShiftTemplate>, zone: TimeZone, now: Instant, planning: Boolean, today: LocalDate
): DayPlan {
    val nowMinute = (now - day.atStartOfDayIn(zone)).inWholeMinutes.toInt()
    class Placed(val from: Int, val to: Int, val planned: Boolean, val item: ShiftItem)
    val placed = items.mapNotNull { item ->
        val startAt = item.start?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@mapNotNull null
        val from = minuteOf(startAt.toLocalDateTime(zone).time)
        val endAt = (item.scheduledEnd ?: item.endedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val length = when {
            endAt != null -> (endAt - startAt).inWholeMinutes.toInt()
            item.active -> nowMinute - from
            else -> 60
        }.coerceAtLeast(30)
        Placed(from, from + length, item.scheduledStart != null, item)
    }
    val crews = mutableListOf<Crew>()
    val own = mutableListOf<Own>()
    placed.filter { it.planned }.groupBy { it.from }.forEach { (from, group) ->
        val start = timeOf(from)
        val atStart = templates.filter { it.start == start }
        if (atStart.isEmpty() && group.size < 2) {
            group.forEach { own += Own(it.from, it.to, it.item) }
            return@forEach
        }
        val to = group.groupingBy { it.to }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key })).first().key
        val end = timeOf(to)
        crews += Crew(from, to, start, end, atStart.filter { it.end == end }.ifEmpty { atStart }, group.map { it.item },
            group.filter { it.to != to }.associate { it.item.id to timeOf(it.to) })
    }
    placed.filterNot { it.planned }.forEach { p ->
        val i = crews.indexOfFirst { p.from >= it.from - 30 && p.from < it.to }
        if (i >= 0) crews[i] = crews[i].with(crews[i].items + p.item) else own += Own(p.from, p.to, p.item)
    }
    if (planning && day >= today) templates.runningOn(day).forEach { t ->
        val from = minuteOf(t.start)
        val to = from + t.minutes.toInt()
        if (day == today && to <= nowMinute) return@forEach
        if (crews.none { it.from == from }) crews += Crew(from, to, t.start, t.end, listOf(t), emptyList())
    }
    val sortedCrews = crews.map { it.with(it.items.sortedBy { item -> item.userName.lowercase() }) }
        .sortedWith(compareBy({ it.from }, { -(it.to - it.from) }))
    placeInLanes(sortedCrews, { it.from }, { it.to }, { c, l -> c.lane = l }, { c, n -> c.lanes = n })
    val sortedOwn = own.sortedWith(compareBy({ it.from }, { -(it.to - it.from) }))
    placeInLanes(sortedOwn, { it.from }, { it.to }, { o, l -> o.lane = l }, { o, n -> o.lanes = n })
    return DayPlan(sortedCrews, sortedOwn)
}

/** The lane at the end of a day for people outside the shifts (it runs to the day's edge): nothing when there's nobody. */
private fun ownLaneWidth(plan: DayPlan): Dp =
    if (plan.ownLanes > 0) OwnInset * 2 + OwnCardWidth * plan.ownLanes + OwnCardGap * (plan.ownLanes - 1) else 0.dp

/** What comes after the shift cards: the gap and the own-hours lane, or just the day's side. */
private fun afterCrews(plan: DayPlan): Dp = if (plan.ownLanes > 0) OwnGap + ownLaneWidth(plan) else Pad

/** What a day needs: its shift cards side by side where they meet, then the lane for own hours. */
private fun dayNeeds(plan: DayPlan, card: Dp): Dp = Pad + card * plan.crewLanes + CardGap * (plan.crewLanes - 1) + afterCrews(plan)

/**
 * The week on the clock. [items] are the shifts the filters leave; [allItems] every shift (to say who already works a day);
 * [addable] the people who can be put on a shift here (their roles show in the lists). [planning] shows usual shifts nobody is on
 * yet (no filter on).
 */
@Composable
internal fun WeekSchedule(
    days: List<LocalDate>, items: List<ShiftItem>, allItems: List<ShiftItem>, addable: List<ShiftStaff>, planning: Boolean,
    zone: TimeZone, today: LocalDate, now: Instant, canAdd: Boolean, phone: Boolean,
    // The day window, when a click on a day opens it (user, 2026-12-06: "this does not have to show in the week, only in the
    // month"; Admin Hub → Shifts passes none).
    onDay: ((LocalDate) -> Unit)?, onOpen: (ShiftItem) -> Unit,
    onEdit: (ShiftItem) -> Unit = {}, onRemove: (ShiftItem) -> Unit = {}, onFix: (ShiftItem) -> Unit = {},
    // Change this shift: the people ticked, the day, the new hours.
    onRetime: (List<ShiftItem>, LocalDate, LocalTime, LocalTime) -> Unit = { _, _, _, _ -> },
    // The page's scrolling, so opening the week glides sideways and down in one move.
    page: PageScroll? = null,
    // The day the ‹ › arrows are on: its column carries the green (today's until they move).
    focus: LocalDate = today,
    // Goes up when a week's number is clicked in the small month: the picked day slides into view even when it was already picked.
    reveal: Int = 0,
    // Goes up when "Current" is clicked in the small month (once the calendar is on today): the opening glide runs again.
    current: Int = 0,
    // A day's heading clicked: the calendar moves to that day, as the ‹ › arrows do (user, 2026-12-09: "if I click 10 up there,
    // it moves the same way as the arrow"). Without it the heading opens the day window ([onDay]).
    onPickDay: ((LocalDate) -> Unit)? = null,
    // Days that start opened whole (the look checks; the page starts with none).
    openWhole: Set<LocalDate> = emptySet(),
    // The days share the whole width between them (Shifts → Day: its one day fills the card); else a day is a seventh of it.
    fill: Boolean = false,
    onAdd: (ShiftStaff, LocalDate, LocalTime, LocalTime) -> Unit
) {
    val templates by ShiftTemplates.all.collectAsState()
    val changes = RowChanges(canAdd, onEdit, onRemove, onFix)
    var editing by remember { mutableStateOf<CrewEdit?>(null) }
    // A day's + (user, 2026-12-09: "we can add a person to a shift, but not outside one; a simple Add for the day"): someone at
    // their own hours that day.
    var addingOn by remember { mutableStateOf<LocalDate?>(null) }
    // Days opened whole (user, 2026-12-09: "the expander is for the whole day: the day that has a scroll bar, Expand opens it
    // full"): shown at their full width, no scrolling of their own; Shrink puts the cap back. Forgotten with another week.
    var opened by remember(days.first()) { mutableStateOf(openWhole) }
    // Pointing anywhere on a day (heading or column) shows its Expand: one hover for both.
    val dayHovers = remember(days.first()) { days.associateWith { MutableInteractionSource() } }
    // Opening a day whole (user, 2026-12-09: "an animation so I understand which one is expanding, it brings it more to the
    // centre"): it grows smoothly while the week slides it to the middle, then a green frame round it fades away.
    val scope = rememberCoroutineScope()
    val flash = remember { androidx.compose.animation.core.Animatable(0f) }
    var flashDay by remember { mutableStateOf<LocalDate?>(null) }
    val byDay = days.associateWith { day -> items.filter { it.start.localDate(zone) == day } }
    val plans = days.associateWith { day -> planOf(day, byDay[day].orEmpty(), templates, zone, now, planning && canAdd, today) }
    // One colour per person on their own hours, the same on every day of the week (by name, so it doesn't jump around).
    val ownColors = plans.values.flatMap { p -> p.own.map { it.item } }.distinctBy { it.userId }.sortedBy { it.userName.lowercase() }
        .mapIndexed { i, item -> item.userId to OwnPalette[i % OwnPalette.size] }.toMap()
    val roleOf = addable.mapNotNull { s -> s.roles.firstOrNull()?.let { s.id to it } }.toMap()
    // The hours shown: from the first shift to the last of the week (past midnight too), at least eight, in whole steps.
    val spans = plans.values.flatMap { p -> p.crews.map { it.from to it.to } + p.own.map { it.from to it.to } }
    var fromHour = spans.minOfOrNull { it.first }?.div(60) ?: 8
    var toHour = spans.maxOfOrNull { it.second }?.let { (it + 59) / 60 } ?: 24
    if (toHour - fromHour < 8) toHour = fromHour + 8
    fromHour = fromHour.coerceAtLeast(0)
    if ((toHour - fromHour) % HourStep != 0) toHour += 1
    val hours = toHour - fromHour
    val axis = timeAxisOf(fromHour, hours, plans.values.flatMap { p -> p.crews.map { it.from to it.to } })
    // Where now is on the grid, when this week holds today.
    val nowY: Dp? = if (today !in days) null else ((now - today.atStartOfDayIn(zone)).inWholeMinutes.toInt() - fromHour * 60)
        .takeIf { it in 0..hours * 60 }?.let { axis.y(it) }
    val nowText = now.toLocalDateTime(zone).time.hhmm()
    // Where to go down to (user, 2026-12-03: "it should scroll down too, to the current shift"): the shift on now today, else the
    // next one today, else the moment now.
    val nowRequester = remember { BringIntoViewRequester() }
    val grid = remember { GridSpot() }
    val target: Int? = plans[today]?.let { p ->
        val nowOfDay = (now - today.atStartOfDayIn(zone)).inWholeMinutes.toInt()
        val spans = p.crews.map { it.from to it.to } + p.own.map { it.from to it.to }
        spans.filter { nowOfDay in it.first until it.second }.minOfOrNull { it.first }
            ?: spans.filter { it.first > nowOfDay }.minOfOrNull { it.first }
            ?: nowOfDay.takeIf { it in fromHour * 60..toHour * 60 }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hourColumn = if (phone) 48.dp else 66.dp
        val gutter = if (phone) 6.dp else DayGutterWidth
        val parts = if (fill) days.size.coerceAtLeast(1) else 7
        val fit = (maxWidth - hourColumn - gutter * (parts - 1)) / parts
        val card = if (phone) PhoneCardWidth else CardWidth
        // What each day's content is laid out on, and what's shown of it: never wider than the cap, unless the window gives every
        // day more anyway (then the days still fill it).
        val fulls = days.associateWith { day -> maxOf(fit, dayNeeds(plans.getValue(day), card) + if (day == days.first()) FirstDayLead else 0.dp) }
        val cap = maxOf(if (phone) PhoneMaxDayWidth else MaxDayWidth, fit)
        // How far each day is opened (0 = at the cap, 1 = whole), moving smoothly between the two.
        val shares = days.associateWith { day -> animateFloatAsState(if (day in opened) 1f else 0f, OpenSpec, label = "open").value }
        val widths = fulls.mapValues { (day, full) -> minOf(full, cap).let { capped -> capped + (full - capped) * shares.getValue(day) } }
        val inner = remember(days.first()) { days.associateWith { ScrollState(0) } }
        val density = LocalDensity.current
        // A week the arrows stepped into (on a day that isn't today) opens with that day in view: Sunday when they went back.
        val awayFromToday = focus in days && focus != today
        val startAt = if (!awayFromToday) 0 else {
            val from = days.takeWhile { it < focus }.fold(0.dp) { sum, d -> sum + widths.getValue(d) + gutter }
            val end = from + widths.getValue(focus)
            with(density) { (end - (maxWidth - hourColumn)).coerceIn(0.dp, from).roundToPx() }
        }
        val slide = rememberScrollState(startAt)
        val lastCurrent = remember { intArrayOf(current) }
        LaunchedEffect(days.first(), current) {
            // Opening glides to today: its column at the left edge, so no day shows cut in half (user, 2026-12-03: "when it opens it
            // navigates exactly to the day that is today"), and down to the shift on now, so it sits near the top with the hour above
            // it showing (a shift in the first hours is already in view). One move, both ways at once, easing in and out (user: "make
            // it smoother"; it was sideways, then a spring down).
            // "Current" (user, 2026-12-09: "a small button that sends to the current shift, as when it's opened the first time")
            // runs the same glide from wherever the page and the days were left: back to today's column, and down to the shift on
            // now or up to the top when that shift is in the first hours.
            val asked = current != lastCurrent[0]
            lastCurrent[0] = current
            if (today !in days || awayFromToday) return@LaunchedEffect
            val before = days.takeWhile { it < today }.fold(0.dp) { sum, d -> sum + widths.getValue(d) + gutter }
            val down = target?.let { it - fromHour * 60 }?.takeIf { it >= 4 * 60 }
            if (!asked && before <= 0.dp && down == null) return@LaunchedEffect
            kotlinx.coroutines.delay(if (asked) 60 else 250)  // the page draws first, so the glide doesn't stutter on its first frames
            val nudge = down?.let { with(density) { (WeekHeadHeight + axis.y(it) - 34.dp).toPx() } }
            val content = page?.content
            val spot = grid.coords
            val y = if (nudge != null && content != null && spot != null && content.isAttached && spot.isAttached)
                (content.localPositionOf(spot, Offset.Zero).y + nudge).toInt() else null
            val glide = androidx.compose.animation.core.tween<Float>(1000, easing = androidx.compose.animation.core.CubicBezierEasing(0.65f, 0f, 0.35f, 1f))
            kotlinx.coroutines.coroutineScope {
                if (before > 0.dp || asked) launch { slide.animateScrollTo(with(density) { before.roundToPx() }, glide) }
                when {
                    y != null && page != null -> launch { page.state.animateScrollTo(y.coerceIn(0, page.state.maxValue), glide) }
                    asked && page != null -> launch { page.state.animateScrollTo(0, glide) }
                    // Without the page's scrolling (a gallery render), ask whatever scrolls above to show it.
                    nudge != null -> launch { nowRequester.bringIntoView(androidx.compose.ui.geometry.Rect(0f, nudge, 1f, nudge + 100_000f)) }
                }
            }
        }
        // A day the arrows move to slides into view when it's off to the side (the opening glide above takes care of today).
        val lastFocus = remember { arrayOf<Any>(focus, reveal) }
        LaunchedEffect(focus, days.first(), reveal) {
            val i = days.indexOf(focus)
            if (i < 0 || (lastFocus[0] == focus && lastFocus[1] == reveal)) return@LaunchedEffect
            lastFocus[0] = focus; lastFocus[1] = reveal
            val from = with(density) { days.take(i).fold(0.dp) { sum, d -> sum + widths.getValue(d) + gutter }.roundToPx() }
            val to = from + with(density) { widths.getValue(focus).roundToPx() }
            val shown = slide.value until slide.value + slide.viewportSize
            if (from < shown.first) slide.animateScrollTo(from, androidx.compose.animation.core.tween(380))
            else if (to > shown.last + 1) slide.animateScrollTo((to - slide.viewportSize).coerceAtLeast(0), androidx.compose.animation.core.tween(380))
        }
        val gridHeight = axis.total

        // The days' headings stay at the top while the page scrolls down the hours (user, 2026-12-09: "when I scroll down, the
        // dates stay at the top, so it's more understandable; give it a try"): how much of the grid has gone above the page's
        // edge, kept below its foot; read only where it's drawn, so scrolling doesn't redo the week.
        val stick = remember { mutableFloatStateOf(0f) }
        val headPx = with(density) { WeekHeadHeight.toPx() }
        val stuck = Modifier.zIndex(1f).graphicsLayer { translationY = stick.floatValue }.drawWithContent {
            drawContent()
            // A soft shadow under the headings once they float over the hours.
            if (stick.floatValue > 0.5f) drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.09f), Color.Transparent), startY = size.height, endY = size.height + 10.dp.toPx()),
                Offset(0f, size.height), Size(size.width, 10.dp.toPx())
            )
        }
        Row(Modifier.fillMaxWidth().bringIntoViewRequester(nowRequester).onGloballyPositioned { c ->
            grid.coords = c
            val seen = c.boundsInWindow()
            if (seen.height > 0f) stick.floatValue = (seen.top - c.positionInWindow().y).coerceIn(0f, (c.size.height - headPx * 2).coerceAtLeast(0f))
        }) {
            // The hours stay where they are; only the days slide.
            Column(Modifier.width(hourColumn).background(Color.White)) {
                Box(stuck.background(Color.White)) { Corner(weekNumber(days.first()), WeekHeadHeight) }
                HourLabels(axis, nowY, nowText)
            }
            Column(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().horizontalScroll(slide)) {
                    Row(stuck) {
                        days.forEachIndexed { i, day ->
                            if (i > 0) DayGutter(gutter, WeekHeadHeight, underline = true)
                            DayHead(day, today, byDay[day].orEmpty(), now, Modifier.width(widths.getValue(day)), focus = focus, inner = inner.getValue(day),
                                onAdd = if (canAdd && day >= today) ({ addingOn = day }) else null,
                                dayHover = dayHovers.getValue(day), flash = { if (flashDay == day) flash.value else 0f },
                                onClick = (onPickDay ?: onDay)?.let { open -> { open(day) } })
                        }
                    }
                    Row(Modifier.drawWithContent {
                        drawContent()
                        nowY?.let { y -> drawLine(NowYellow.copy(alpha = 0.42f), Offset(0f, y.toPx()), Offset(size.width, y.toPx()), 1.5.dp.toPx()) }
                    }) {
                        days.forEachIndexed { i, day ->
                            if (i > 0) DayGutter(gutter, gridHeight)
                            DayColumn(
                                day, plans.getValue(day), fulls.getValue(day), widths.getValue(day), inner.getValue(day), if (i == 0) Pad + FirstDayLead else Pad,
                                today, focus, now, zone, axis,
                                canAdd && day >= today, addable, roleOf, allItems.filter { it.start.localDate(zone) == day && it.status != "CANCELLED" },
                                changes, ownColors, dayHovers.getValue(day),
                                whole = when {
                                    day in opened -> DayWhole(true) { opened = opened - day }
                                    fulls.getValue(day) > cap -> DayWhole(false) {
                                        opened = opened + day
                                        // Where the week ends up: the opened day in the middle (its left edge when it's wider than
                                        // the window), and the slide runs with the growing so it never asks for room not there yet.
                                        val after = days.associateWith { d -> if (d in opened) fulls.getValue(d) else minOf(fulls.getValue(d), cap) }
                                        val before = days.takeWhile { it < day }.fold(0.dp) { sum, d -> sum + after.getValue(d) + gutter }
                                        val total = days.fold(0.dp) { sum, d -> sum + after.getValue(d) } + gutter * (days.size - 1)
                                        scope.launch {
                                            val view = slide.viewportSize.toFloat()
                                            val from = with(density) { before.toPx() }
                                            val wide = with(density) { fulls.getValue(day).toPx() }
                                            val most = (with(density) { total.toPx() } - view).coerceAtLeast(0f)
                                            val target = (if (wide >= view) from else from + wide / 2 - view / 2).coerceIn(0f, most)
                                            val start = slide.value.toFloat()
                                            androidx.compose.animation.core.Animatable(0f).animateTo(1f, OpenSpec) {
                                                slide.dispatchRawDelta(start + (target - start) * value - slide.value)
                                            }
                                            slide.scrollTo(target.roundToInt())
                                        }
                                        scope.launch {
                                            flashDay = day
                                            flash.snapTo(1f)
                                            kotlinx.coroutines.delay(650)
                                            flash.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
                                        }
                                    }
                                    else -> null
                                },
                                flash = { if (flashDay == day) flash.value else 0f },
                                maxCard = if (fill) DayCardMaxWidth else null,
                                onDay = onDay?.let { open -> { open(day) } }, onOpen = onOpen,
                                onAdd = { person, start, end -> onAdd(person, day, start, end) },
                                onChange = { crew -> editing = CrewEdit(day, crew.title, crew.start, crew.end, crew.items) }
                            )
                        }
                    }
                }
                DaysScrollbar(slide, page)
            }
        }
    }
    editing?.let { edit ->
        ChangeShiftDialog(edit, zone, now, roleOf, onDismiss = { editing = null }) { people, start, end ->
            editing = null
            onRetime(people, edit.day, start, end)
        }
    }
    addingOn?.let { day ->
        SpecificHoursDialog(day, addable, busyAtOf(allItems.filter { it.start.localDate(zone) == day && it.status != "CANCELLED" }, zone),
            if (ShiftMock.on) ShiftMock.busyElsewhere(day, today) else emptyMap(), onDismiss = { addingOn = null }) { person, start, end ->
            addingOn = null
            onAdd(person, day, start, end)
        }
    }
}

/** Who already works a day, and when ("09:00–17:00, 18:00–22:00"), by person. */
private fun busyAtOf(dayItems: List<ShiftItem>, zone: TimeZone): Map<String, String> =
    dayItems.groupBy { it.userId }.mapValues { (_, s) -> s.joinToString(", ") { "${it.start.clock(zone)}–${(it.scheduledEnd ?: it.endedAt).clock(zone)}" } }

/**
 * A thin bar under the days that shows there are more to the side and can be dragged (desktop; touch screens show none). With
 * the [page] it sits in, it stays at the bottom of the window while its grid is in view (user, 2026-12-06: "I don't like you have
 * to scroll till the end to go right"): it rises from its place to the window's bottom edge, on a white strip over the cards,
 * and never higher than the days' headings.
 */
@Composable
internal fun DaysScrollbar(slide: ScrollState, page: PageScroll? = null) {
    if (ScrollbarGap == 0.dp || slide.maxValue <= 0 || slide.maxValue == Int.MAX_VALUE) return
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val density = LocalDensity.current
    val spot = remember { BarSpot() }
    val headroom = with(density) { (WeekHeadHeight + 12.dp).toPx() }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(16.dp)
            .onGloballyPositioned { spot.coords = it }
            .offset { IntOffset(0, -spot.lift(page, headroom)) }
            .drawBehind {
                if (spot.lift(page, headroom) > 0) {
                    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                    drawRoundRect(Color.White.copy(alpha = 0.94f), cornerRadius = r)
                    drawRoundRect(Kit.Border, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                }
            }
            .hoverable(hover).padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        val bar = barThumb(constraints.maxWidth, slide, with(density) { 48.dp.toPx() }) ?: return@BoxWithConstraints
        val drag = rememberDraggableState { delta -> slide.dispatchRawDelta(delta * slide.maxValue / bar.room) }
        Box(
            Modifier.offset { IntOffset(bar.x(slide), 0) }.width(with(density) { bar.thumb.toDp() }).fillMaxHeight()
                .clip(RoundedCornerShape(50)).background(Kit.Ink.copy(alpha = if (hovered) 0.32f else 0.18f))
                .draggable(drag, Orientation.Horizontal)
        )
    }
}

/**
 * A scrollbar's thumb on a [track] of pixels, or null when there's nothing to scroll (the days fit again after a resize or a view
 * change) or no width yet. Where it is ([x]) is read when placed, so it never divides by a scroll that has just gone to nothing
 * (that crashed with "Cannot round NaN value").
 */
private class BarThumb(val thumb: Float, val room: Float) {
    fun x(scroll: ScrollState): Int {
        val max = scroll.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) return 0
        val x = scroll.value.toFloat() / max * room
        return if (x.isFinite()) x.roundToInt() else 0
    }
}

private fun barThumb(track: Int, scroll: ScrollState, least: Float): BarThumb? {
    val max = scroll.maxValue
    if (track <= 0 || track == androidx.compose.ui.unit.Constraints.Infinity || max <= 0 || max == Int.MAX_VALUE) return null
    val width = track.toFloat()
    val thumb = (width * width / (width + max)).coerceIn(minOf(least, width), width)
    return BarThumb(thumb, (width - thumb).coerceAtLeast(1f))
}

/** Where a days scrollbar sits in its grid, before it rises; kept as state, so the bar places itself again once it's known. */
private class BarSpot { var coords: LayoutCoordinates? by mutableStateOf(null) }

/**
 * How far the bar rises to stay at the bottom of what the page shows: 0 while its own place is in view, at most up to [headroom]
 * below the top of its grid (when the whole grid is further down the page, the bar stays out of sight with it).
 */
private fun BarSpot.lift(page: PageScroll?, headroom: Float): Int {
    // Read first, every time: a scroll or a size change then places the bar again.
    val shownTo = page?.state?.let { it.value + it.viewportSize } ?: return 0
    val bar = coords ?: return 0
    val content = page.content ?: return 0
    if (!bar.isAttached || !content.isAttached) return 0
    val over = content.localPositionOf(bar, Offset.Zero).y + bar.size.height - shownTo
    if (over <= 0f) return 0
    val inGrid = bar.parentLayoutCoordinates?.takeIf { it.isAttached }?.localPositionOf(bar, Offset.Zero)?.y ?: return 0
    return over.coerceAtMost((inGrid - headroom).coerceAtLeast(0f)).roundToInt()
}

/** The strip between two days; in the headings it keeps their line along the bottom. */
@Composable
internal fun DayGutter(width: Dp, height: Dp, underline: Boolean = false) {
    Box(Modifier.width(width).height(height).background(GutterFill).drawBehind {
        drawLine(GutterLine, Offset(0.5f, 0f), Offset(0.5f, size.height), 1f)
        if (underline) drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
    })
}

/** The ISO week number: the week its Thursday falls in. */
internal fun weekNumber(monday: LocalDate): Int = (monday.plus(DatePeriod(days = 3)).dayOfYear - 1) / 7 + 1

/** Top left: the week's number. */
@Composable
private fun Corner(week: Int, height: Dp) {
    Box(
        Modifier.fillMaxWidth().height(height).drawBehind {
            drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
        },
        Alignment.Center
    ) {
        Text("W$week", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.5.sp, letterSpacing = 0.6.sp, color = Kit.Faint, maxLines = 1)
    }
}

@Composable
private fun HourLabels(axis: TimeAxis, nowY: Dp? = null, nowText: String = "") {
    Box(Modifier.fillMaxWidth().height(axis.total)) {
        (0 until axis.hours step HourStep).forEach { i ->
            Text(
                "${((axis.fromHour + i) % 24).toString().padStart(2, '0')}:00",
                // Every time just under its line, so the gaps between them are all the same (the first one can't sit across the top edge).
                Modifier.align(Alignment.TopEnd).offset(y = axis.top(i) + 3.dp).padding(end = 12.dp),
                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Muted, maxLines = 1
            )
        }
        // Now, as a small tag on its line (it covers an hour it sits on).
        if (nowY != null) Text(nowText, Modifier.align(Alignment.TopEnd).offset(y = nowY - 8.dp).padding(end = 8.dp).clip(RoundedCornerShape(50))
            .background(NowTagFill).padding(horizontal = 6.dp, vertical = 1.dp),
            fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.sp, color = NowTagInk, maxLines = 1, translate = false)
    }
}

/**
 * A day on top, on one slim line: the weekday over the date on the left (today's date in a green circle), the special day in the
 * middle, how many work and who's on now (or the hours) on the right, then the day's +. The [focus] day (where the ‹ › arrows are; today until they move, user 2026-12-07: "when I click next it
 * emphasises the next day") has the soft green and the bar along the top. A click opens the day window.
 */
@Composable
internal fun DayHead(
    day: LocalDate, today: LocalDate, shifts: List<ShiftItem>, now: Instant, modifier: Modifier, todayTag: Boolean = true, focus: LocalDate = today,
    // The day's own sideways scrolling (wider than the cap): a thin bar along the heading's foot shows and moves it.
    inner: ScrollState? = null,
    // Add someone that day at their own hours (a + at the heading's right).
    onAdd: (() -> Unit)? = null,
    // The whole day's hover (heading and column), which shows the day's Expand arrow.
    dayHover: MutableInteractionSource? = null,
    // The day just opened whole: its frame's top and sides, fading (see [openedFrame]).
    flash: () -> Float = { 0f },
    onClick: (() -> Unit)?
) {
    val isToday = day == today
    val glow = focusGlow(day, focus)
    val past = day < today
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val kept = shifts.filter { it.status != "CANCELLED" }
    val looks = kept.map { lookOf(it, now) }
    val problems = looks.count { it == ShiftLook.MISSED || it == ShiftLook.NO_CLOCK_IN || it == ShiftLook.LATE }
    val onNow = looks.count { it == ShiftLook.ON_DUTY || it == ShiftLook.ON_BREAK }
    val people = kept.map { it.userId }.distinct().size
    // A holiday or an event night (user, 2026-12-09: "if it's Valentine's Day or Christmas I want to see it"): its tag after the
    // date (under it on today), the heading lightly tinted with its colour, and the day's column below lights up (no coloured line along
    // the foot: user, 2026-12-09: "remove the purple border, I don't like it").
    val special = specialDayOf(day)
    Box(modifier.height(WeekHeadHeight)) {
    Row(
        Modifier.fillMaxSize().clipToBounds()
            .background(lerp(when { hovered && onClick != null -> Color(0xFFF8FAF7); past -> PastCanvas; else -> Color.White }, TodayCanvas, glow.share))
            .then(if (special != null) Modifier.background(special.kind.color.copy(alpha = if (past) 0.04f else 0.07f)) else Modifier)
            .drawBehind {
                drawLine(GutterLine, Offset(0f, 0f), Offset(0f, size.height), 1f)
                drawLine(Kit.Border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
                focusBar(glow, 3.dp.toPx())
                flash().takeIf { it > 0f }?.let { f -> openedFrame(f, top = true) }
            }
            .hoverable(hover).then(if (dayHover != null) Modifier.hoverable(dayHover) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = 8.dp, end = 10.dp, top = 1.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Tidier (user, 2026-12-09: "I like it, but it's a little messy"): three parts that line up on every day. The date as a
        // calendar writes it, the weekday over the number (today's number in a green circle, a red dot on it when a shift needs a
        // look); the event in the middle, its picture and name with what kind of day it is under; who works on the right; then a
        // soft round +.
        val faded = past
        Column(Modifier.width(34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day.weekdayShort().uppercase(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 9.5.sp, letterSpacing = 0.9.sp,
                color = when { isToday -> Kit.Green; faded -> Kit.Faint; else -> Kit.Muted }, maxLines = 1)
            Box(Modifier.padding(top = 1.dp).size(25.dp)) {
                val ringed = isToday && todayTag
                Box(Modifier.fillMaxSize().clip(CircleShape).then(if (ringed) Modifier.background(Kit.Green) else Modifier), Alignment.Center) {
                    Text("${day.day}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = if (ringed) 13.5.sp else 16.sp, letterSpacing = (-0.3).sp,
                        color = when { ringed -> Color.White; isToday -> Kit.Green; faded -> Kit.Faint; else -> Kit.Ink }, maxLines = 1)
                }
                if (problems > 0 && !past) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp).size(8.dp).clip(CircleShape)
                    .background(Color.White).padding(1.5.dp).clip(CircleShape).background(Kit.Danger))
            }
        }
        Box(Modifier.weight(1f).padding(start = 4.dp)) {
            if (special != null) Row(Modifier.alpha(if (past) 0.55f else 1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(19.dp).clip(CircleShape).background(special.kind.color), Alignment.Center) {
                    Icon(special.icon, null, Modifier.size(11.dp), tint = Color.White)
                }
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text(special.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 12.sp,
                        color = special.kind.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(special.kind.label, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 8.5.sp, lineHeight = 10.sp, color = special.kind.ink.copy(alpha = 0.7f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(if (people == 0) "Nobody" else if (past) "$people worked" else "$people working", fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp, color = if (people == 0 || past) Kit.Faint else Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (onNow > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PulseDot(Kit.Green)
                Text("$onNow on now", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, color = Kit.Green, maxLines = 1)
            } else if (people > 0) Text(hoursText(kept.sumOf { shiftMinutes(it) }), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 10.5.sp,
                color = if (past) Kit.Faint else Kit.Muted, maxLines = 1)
        }
        val dayName = "${day.weekdayShort()} ${day.shortDay()}"
        if (onAdd != null) com.saporini.mobile_desktop.core.ui.HoverTooltip("Add someone on $dayName") { AddDayButton(onAdd) }
    }
    if (inner != null) DayInnerBar(inner, Modifier.align(Alignment.BottomStart))
    }
}

/**
 * A thin bar along the foot of a day's heading while the day is wider than the cap: where its own sideways scroll is, darker on
 * hover, and it can be dragged.
 */
@Composable
private fun DayInnerBar(inner: ScrollState, modifier: Modifier) {
    if (ScrollbarGap == 0.dp || inner.maxValue <= 0 || inner.maxValue == Int.MAX_VALUE) return
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val density = LocalDensity.current
    // A thin line, no track (tidier heading, user 2026-12-09); thicker and darker under the mouse, and it can be dragged.
    BoxWithConstraints(modifier.fillMaxWidth().height(8.dp).hoverable(hover).padding(horizontal = 10.dp)) {
        val bar = barThumb(constraints.maxWidth, inner, with(density) { 36.dp.toPx() }) ?: return@BoxWithConstraints
        val drag = rememberDraggableState { delta -> inner.dispatchRawDelta(delta * inner.maxValue / bar.room) }
        Box(
            Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp).offset { IntOffset(bar.x(inner), 0) }.width(with(density) { bar.thumb.toDp() })
                .height(if (hovered) 4.dp else 2.5.dp).clip(RoundedCornerShape(50)).background(Kit.Ink.copy(alpha = if (hovered) 0.32f else 0.16f))
                .draggable(drag, Orientation.Horizontal)
        )
    }
}

/** A day on the clock: two-hour lines, its shift cards, the lane for own hours, and today's red line at the moment now. */
@Composable
private fun DayColumn(
    day: LocalDate, plan: DayPlan, width: Dp, shown: Dp, inner: ScrollState, lead: Dp, today: LocalDate, focus: LocalDate, now: Instant, zone: TimeZone, axis: TimeAxis,
    canAdd: Boolean, addable: List<ShiftStaff>, roleOf: Map<String, String>, dayItems: List<ShiftItem>, changes: RowChanges,
    ownColors: Map<String, Color>, dayHover: MutableInteractionSource, whole: DayWhole?, flash: () -> Float,
    // The widest a shift card gets (Day); none = the cards share the day's width (Week).
    maxCard: Dp? = null,
    onDay: (() -> Unit)?, onOpen: (ShiftItem) -> Unit, onAdd: (ShiftStaff, LocalTime, LocalTime) -> Unit, onChange: (Crew) -> Unit
) {
    val isToday = day == today
    val glow = focusGlow(day, focus)
    val past = day < today
    val origin = axis.fromHour * 60
    val hours = axis.hours
    val nowMinute = (now - day.atStartOfDayIn(zone)).inWholeMinutes.toInt() - origin
    // Who already works that day, and when (shown in the + lists), and who is at another branch then.
    val busyAt = busyAtOf(dayItems, zone)
    val elsewhere = if (ShiftMock.on) ShiftMock.busyElsewhere(day, today) else emptyMap()
    fun y(minute: Int) = axis.y(minute - origin) + CardTopGap
    // A card leaves room above and below it, so two shifts that follow each other don't touch.
    fun tall(from: Int, to: Int, least: Dp) = (axis.y(to - origin) - axis.y(from - origin) - CardTopGap * 2).coerceAtLeast(least)
    // With a [maxCard] the cards keep to their own width and the own-hours lane comes right after them; the room left over goes
    // half on each side, so they sit in the middle of the day (user, 2026-12-10: "great job, just put it in the centre").
    val room = width - lead - afterCrews(plan)
    val crewArea = if (maxCard == null) room
        else minOf(room, (maxCard * plan.crewLanes + CardGap * (plan.crewLanes - 1)).coerceAtLeast(0.dp))
    val start = lead + ((room - crewArea) / 2).coerceAtLeast(0.dp)
    // A day before today is a record (user, 2026-12-03: "the days before are records, like disabled: only who worked, nothing to
    // change"): faded cards, no buttons; a click on someone still opens their shift.
    val rowChanges = if (past) changes.off() else changes
    val fade = if (past) Modifier.graphicsLayer { alpha = PastFade } else Modifier
    Box(
        Modifier.width(shown).height(axis.total).clipToBounds().hoverable(dayHover)

            .background(lerp(if (past) PastCanvas else Color.White, TodayCanvas, glow.share))
            .then(if (onDay != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDay) else Modifier)
            .drawWithContent {
                for (i in HourStep until hours step HourStep) axis.top(i).toPx().let { line -> drawLine(GridLine, Offset(0f, line), Offset(size.width, line), 1f) }
                drawLine(GutterLine, Offset(0f, 0f), Offset(0f, size.height), 1f)
                drawContent()
                // The moment now in today's column: the week's soft yellow line a little stronger, over the cards so it shows, with
                // a small dot where the day starts.
                if (isToday && nowMinute in 0..(hours * 60)) {
                    val yNow = axis.y(nowMinute).toPx()
                    drawLine(NowYellow.copy(alpha = 0.5f), Offset(0f, yNow), Offset(size.width, yNow), 1.5.dp.toPx())
                    drawCircle(NowYellow, 3.5.dp.toPx(), Offset(4.dp.toPx(), yNow))
                }
                // Just opened whole: a green wash and frame (its sides and foot here, the top on the heading), fading away.
                flash().takeIf { it > 0f }?.let { f -> openedFrame(f, top = false) }
            }
    ) {
      // Wider than the cap: the day's own content slides sideways ([width] is what it needs, [shown] what the week gives it).
      Box(Modifier.fillMaxSize().then(if (width > shown) Modifier.fadingEdges(inner, 36.dp) else Modifier).horizontalScroll(inner, enabled = width > shown).width(width)) {
        // The own-hours lane: a soft strip from after the gap to the day's edge, its cards with the same room on both sides.
        val laneStart = start + crewArea + OwnGap
        if (plan.ownLanes > 0) Box(
            Modifier.offset(x = laneStart).then(if (maxCard != null) Modifier.fillMaxHeight().width(ownLaneWidth(plan)) else Modifier.fillMaxSize())
                .background(lerp(LaneTint, Color(0xFFF0F6EE), glow.share))
                .drawBehind { drawLine(GridLine, Offset(0f, 0f), Offset(0f, size.height), 1f) }
        )
        plan.crews.forEach { crew ->
            // Every card one lane wide, the day's widest count (user, 2026-12-09: "the width of one shift stays the same; expanding
            // is for the shifts on the right"): a shift alone at its hours no longer stretches over the lanes beside it.
            val lanes = plan.crewLanes
            val laneWidth = (crewArea - CardGap * (lanes - 1)) / lanes
            val height = tall(crew.from, crew.to, 38.dp)
            val ended = past || (isToday && crew.to - origin <= nowMinute)
            val live = isToday && nowMinute in (crew.from - origin) until (crew.to - origin)
            val changeable = canAdd && !ended && changeableOn(crew.items, now).isNotEmpty()
            ShiftCard(
                crew, now, zone, live, done = ended, canAdd = canAdd && !ended, height = height,
                modifier = Modifier.offset(x = start + (laneWidth + CardGap) * crew.lane, y = y(crew.from)).then(fade).width(laneWidth).height(height),
                roleOf = roleOf, people = addable.filter { crew.fits(it) }, busyAt = busyAt, elsewhere = elsewhere, changes = rowChanges,
                onDay = onDay, onOpen = onOpen, onAdd = { onAdd(it, crew.start, crew.end) },
                onChange = if (changeable) ({ onChange(crew) }) else null
            )
        }
        plan.own.forEach { o ->
            val height = tall(o.from, o.to, 64.dp)
            OwnCard(o, ownColors[o.item.userId] ?: Kit.Grey, zone, now, height,
                Modifier.offset(x = laneStart + OwnInset + (OwnCardWidth + OwnCardGap) * o.lane, y = y(o.from)).then(fade).width(OwnCardWidth).height(height)) { onOpen(o.item) }
        }
      }
      // A day wider than the cap: pointing at it brings a small tab on the middle of its right edge (user, 2026-12-09: "when you
      // hover, on the middle right, an arrow, something simple, which expands it"; then "too big, not connecting with the right
      // part; it stays in the middle, you scroll there"): › opens it whole, ‹ puts it back. Touch screens can't point: there it
      // always shows.
      if (whole != null) {
          val dayHovered by dayHover.collectIsHoveredAsState()
          val seen by animateFloatAsState(if (dayHovered || ScrollbarGap == 0.dp) 1f else 0f, tween(160), label = "expand")
          if (seen > 0f) ExpandArrow(whole, Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = seen; translationX = (1f - seen) * 6.dp.toPx() })
      }
    }
}

/** The page's scrolling and its content (set by the page), so the week can glide down to the shift on now. */
internal class PageScroll(val state: ScrollState) { var content: LayoutCoordinates? = null }

/** Where the week's grid sits, kept outside of composition (it's only read when gliding). */
private class GridSpot { var coords: LayoutCoordinates? = null }

/** How a shift's people are doing, for its figures. */
private class CrewState(val onNow: Int, val notIn: Int, val toCheck: Int)

private fun crewState(crew: Crew, now: Instant): CrewState {
    val looks = crew.items.map { lookOf(it, now) }
    return CrewState(
        onNow = looks.count { it == ShiftLook.ON_DUTY || it == ShiftLook.ON_BREAK },
        notIn = looks.count { it == ShiftLook.LATE },
        toCheck = looks.count { it == ShiftLook.NO_CLOCK_IN || it == ShiftLook.MISSED }
    )
}

/**
 * A shift on the week, as a white card (user, 2026-12-03: "make the card white, no need for colours; a 3D icon; list the users
 * there, scrollable; more data"). On top the part of the day's 3D picture with the shift's name, its hours and its length; then a
 * line of figures (how many people, the hours planned or worked, who's on now, not in yet or to check); under a line, everyone on
 * it, one a row with their face, name, role and how they're doing, in a list that scrolls inside the card; Add someone at the foot.
 * The one running now has a green frame and "Now"; a usual shift nobody is on yet has a dashed frame. The top opens the day window.
 */
@Composable
private fun ShiftCard(
    crew: Crew, now: Instant, zone: TimeZone, live: Boolean, done: Boolean, canAdd: Boolean, height: Dp, modifier: Modifier,
    roleOf: Map<String, String>, people: List<ShiftStaff>, busyAt: Map<String, String>, elsewhere: Map<String, String>, changes: RowChanges,
    onDay: (() -> Unit)?, onOpen: (ShiftItem) -> Unit, onAdd: (ShiftStaff) -> Unit, onChange: (() -> Unit)? = null
) {
    val part = dayPartOf(crew.start)
    val empty = crew.items.isEmpty()
    val shape = RoundedCornerShape(12.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val headHover = remember { MutableInteractionSource() }
    val headHovered by headHover.collectIsHoveredAsState()
    var picking by remember { mutableStateOf(false) }
    val touch = ScrollbarGap == 0.dp
    // What fits: the figures from a medium card up, the list once there's room for a row or two.
    val showFigures = !empty && height >= 200.dp
    val showList = !empty && height >= 150.dp
    val ink = if (live) LiveInk else PlainInk
    Column(
        modifier
            .then(
                if (live) Modifier.shadow(if (hovered) 10.dp else 6.dp, shape, ambientColor = Kit.Green.copy(alpha = 0.2f), spotColor = Kit.Green.copy(alpha = 0.4f))
                else Modifier.shadow(if (hovered) 5.dp else 1.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.09f))
            )
            .clip(shape).then(if (live) Modifier.background(LiveBrush) else Modifier.background(Color.White))
            .then(
                when {
                    live -> Modifier
                    empty -> Modifier.drawBehind {
                        drawRoundRect(Faint, cornerRadius = CornerRadius(12.dp.toPx()),
                            style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                    }
                    else -> Modifier.border(1.dp, if (hovered) LineHover else Line, shape)
                }
            )
            .hoverable(hover)
    ) {
        // The picture, the name and the hours.
        Row(
            Modifier.fillMaxWidth().hoverable(headHover).then(if (onDay != null) Modifier.clickable(onClick = onDay) else Modifier)
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = if (showFigures) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(painterResource(pictureOf(part)), null, Modifier.size(40.dp).alpha(if (done) 0.8f else 1f), contentScale = ContentScale.Fit)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(crew.title, Modifier.weight(1f, fill = false), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        letterSpacing = (-0.2).sp, color = ink.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // On the green card "Now" is a white pill with green words, like Finance's due date.
                    if (live) Text("Now", Modifier.padding(start = 7.dp).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 7.dp, vertical = 1.dp),
                        fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.sp, color = Kit.Green, maxLines = 1)
                }
                Text("${crew.start.hhmm()} – ${crew.end.hhmm()}", Modifier.padding(top = 1.dp), fontFamily = Inter(), fontWeight = FontWeight.Medium,
                    fontSize = 12.sp, color = ink.muted, maxLines = 1)
            }
            // Its length; pointing at the top brings Change this shift in its place (touch screens: a ⋮ with it).
            when {
                onChange != null && touch -> RowActionsMenu(listOf(RowAction("Change this shift", Icons.Outlined.Edit) { onChange() }))
                onChange != null && headHovered -> Box(Modifier.padding(start = 8.dp)) {
                    SmallAction(Icons.Outlined.Edit, "Change ${crew.title} for everyone on it", Ink, onChange)
                }
                else -> Text(hoursText((crew.to - crew.from).toLong()), Modifier.padding(start = 8.dp, end = 2.dp), fontFamily = Inter(),
                    fontWeight = FontWeight.Medium, fontSize = 12.sp, color = ink.muted, maxLines = 1)
            }
        }
        if (showFigures) CrewFigures(crew, crewState(crew, now), done, ink, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink.line))
        when {
            empty -> Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Nobody on it yet", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = ink.title, maxLines = 1)
                Text(if (canAdd) "Add the people who work it." else "Nobody worked it.", Modifier.padding(top = 2.dp), fontFamily = Inter(),
                    fontSize = 12.sp, color = ink.muted, maxLines = 2)
            }
            // Under their role, like the + list (user, 2026-12-06: "even here show categorized like manager …").
            showList -> ScrollColumn(Modifier.weight(1f).fillMaxWidth().padding(start = 6.dp, top = 2.dp, bottom = 4.dp)) {
                crew.items.groupBy { staffGroupOf(listOfNotNull(roleOf[it.userId])) }.toList().sortedBy { (g, _) -> g.order }
                    .forEachIndexed { i, (group, members) ->
                        CrewGroupHeading(group, members.size, ink, first = i == 0)
                        members.forEach { item -> PersonRow(item, crew.ends[item.id], crew.start to crew.end, zone, now, changes, ink) { onOpen(item) } }
                    }
            }
            else -> Row(Modifier.weight(1f).fillMaxWidth().then(if (onDay != null) Modifier.clickable(onClick = onDay) else Modifier).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${crew.items.size} people", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.5.sp, color = ink.title, maxLines = 1)
            }
        }
        if (canAdd) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink.line))
            Box {
                AddRow(ink) { picking = true }
                AddPersonMenu(picking, { picking = false }, "Add to ${crew.title} · ${crew.start.hhmm()}–${crew.end.hhmm()}", people,
                    crew.items.mapTo(HashSet()) { it.userId }, busyAt, elsewhere) { picking = false; onAdd(it) }
            }
        }
    }
}

/** A role's heading inside a shift card: its icon (its colour on a white card), its name and how many are on it. */
@Composable
private fun CrewGroupHeading(group: StaffGroup, count: Int, ink: CardInk, first: Boolean) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = if (first) 6.dp else 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(groupIcon(group), null, Modifier.size(12.dp), tint = if (ink.live) ink.muted else groupColor(group))
        Text(group.readable(), Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, letterSpacing = 0.sp,
            color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = ink.faint, translate = false)
    }
}

/** A shift's figures on one line: people, hours (planned, or worked once it's over), and who's on now, not in yet or to check. */
@Composable
private fun CrewFigures(crew: Crew, state: CrewState, done: Boolean, ink: CardInk, modifier: Modifier) {
    val minutes = if (done) crew.items.sumOf { it.workedMinutes }
        else crew.items.sumOf { item -> item.plannedMinutes().takeIf { it > 0 } ?: (crew.to - crew.from).toLong() }
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Figure("${crew.items.size}", if (crew.items.size == 1) "person" else "people", ink)
        Figure(hoursText(minutes), if (done) "worked" else "planned", ink)
        if (state.onNow > 0) Figure("${state.onNow}", "on now", ink, ink.onNow, pulse = true)
        if (state.notIn > 0) Figure("${state.notIn}", "not in yet", ink, ink.late)
        if (state.toCheck > 0) Figure("${state.toCheck}", "to check", ink, ink.problem)
    }
}

@Composable
private fun Figure(value: String, label: String, ink: CardInk, color: Color = ink.title, pulse: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (pulse) Box(Modifier.padding(end = 6.dp)) { PulseDot(color) }
        Text(value, Modifier.alignByBaseline(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = color, maxLines = 1)
        Text(label, Modifier.alignByBaseline().padding(start = 4.dp), fontFamily = Inter(), fontSize = 11.5.sp, color = ink.muted, maxLines = 1)
    }
}

/** How someone on a shift is doing, as the words at the end of their row: what it is now, then a detail under it. */
private class RowWords(val text: String?, val color: Color, val icon: ImageVector? = null, val pulse: Boolean = false, val detail: String? = null)

private fun rowWords(item: ShiftItem, look: ShiftLook, ownEnd: LocalTime?, zone: TimeZone, hours: Pair<LocalTime, LocalTime>? = null): RowWords {
    val f = item.facts()
    val fact = f?.let { factPillsOf(it, short = true).firstOrNull() }
    val inAt = item.startedAt?.let { "in at ${it.clock(zone)}" }
    val until = ownEnd?.let { "until ${it.hhmm()}" }
    return when (look) {
        ShiftLook.ON_DUTY -> RowWords("On now", OnGreen, pulse = true, detail = until ?: fact?.first ?: inAt)
        ShiftLook.ON_BREAK -> RowWords("On break", LateAmber, Icons.Outlined.Coffee, detail = inAt)
        ShiftLook.LATE -> RowWords("Not in yet", LateAmber, Icons.Outlined.HourglassTop, detail = "from ${item.scheduledStart.clock(zone)}")
        ShiftLook.NO_CLOCK_IN -> if (f?.forgotClockOut == true) RowWords("Not clocked out", ProblemRed, Icons.Outlined.TimerOff, detail = f.leftAt?.let { "left at $it" })
            else RowWords("No clock-in", ProblemRed, Icons.Outlined.ReportProblem)
        ShiftLook.MISSED -> RowWords(if (f?.notWorked == true) "Not worked" else "Missed", ProblemRed, Icons.Outlined.PersonOff)
        ShiftLook.CANCELLED -> RowWords("Cancelled", Faint)
        ShiftLook.WORKED -> {
            // The times they really worked, only when they aren't the shift's own (in late, out later).
            val worked = "${item.startedAt.clock(zone)}–${item.endedAt.clock(zone)}"
            val same = hours != null && worked == "${hours.first.hhmm()}–${(ownEnd ?: hours.second).hhmm()}"
            RowWords(hoursText(item.workedMinutes), Ink, detail = fact?.first ?: worked.takeUnless { same })
        }
        ShiftLook.PLANNED -> fact?.let { RowWords(it.first, it.second, it.third, detail = until) } ?: RowWords(until, Muted)
    }
}

/** What can be changed from a row: who may change shifts, and what changing, removing and fixing one opens. */
private class RowChanges(val allowed: Boolean, val edit: (ShiftItem) -> Unit, val remove: (ShiftItem) -> Unit, val fix: (ShiftItem) -> Unit) {
    /** The same, with nothing to change (a day before today). */
    fun off() = RowChanges(false, edit, remove, fix)
}

/**
 * Someone on a shift, small (user, 2026-12-03: "the names are so big"): their face (a green dot while on now), name and role, and
 * how they're doing at the end. Pointing at the row brings its buttons in place of those words (user: "an add button, or remove;
 * it should be very changeable"): a planned shift has Change hours and Remove, a worked one Fix hours; touch screens keep a ⋮ with
 * the same. A click on the row opens the shift.
 */
@Composable
private fun PersonRow(
    item: ShiftItem, ownEnd: LocalTime?, hours: Pair<LocalTime, LocalTime>, zone: TimeZone, now: Instant, changes: RowChanges,
    ink: CardInk, onClick: () -> Unit
) {
    val look = lookOf(item, now)
    val words = rowWords(item, look, ownEnd, zone, hours)
    val wordColor = ink.tone(words.color)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val facts = item.facts()
    val ended = item.scheduledEnd?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let { it < now } == true
    val canEdit = changes.allowed && item.status == "SCHEDULED" && look == ShiftLook.PLANNED
    val canFix = changes.allowed && facts?.notWorked != true &&
        (item.status == "CLOSED" || item.status == "MISSED" || (item.status == "SCHEDULED" && ended) || facts?.forgotClockOut == true)
    val first = item.userName.substringBefore(' ')
    val actions = buildList {
        if (canEdit) {
            add(RowAction("Change hours", Icons.Outlined.Edit) { changes.edit(item) })
            add(RowAction("Remove from this shift", Icons.Outlined.PersonRemove, danger = true) { changes.remove(item) })
        } else if (canFix) add(RowAction("Fix worked hours", Icons.Outlined.EditNote) { changes.fix(item) })
    }
    val touch = ScrollbarGap == 0.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = 34.dp).clip(RoundedCornerShape(8.dp)).background(if (hovered) ink.hover else Color.Transparent)
            .hoverable(hover).clickable(onClick = onClick).padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(Modifier.size(26.dp)) {
            ShiftAvatar(item.userName, 26.dp)
            if (look == ShiftLook.ON_DUTY) Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(Color.White).padding(2.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(OnGreen))
            }
        }
        // The role is the heading above (no line under each name any more).
        Text(item.userName, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp,
            color = if (look == ShiftLook.CANCELLED) ink.faint else ink.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        when {
            touch && actions.isNotEmpty() -> RowActionsMenu(actions)
            hovered && actions.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canEdit) {
                    SmallAction(Icons.Outlined.Edit, "Change $first's hours", Ink) { changes.edit(item) }
                    SmallAction(Icons.Outlined.PersonRemove, "Remove $first from this shift", ProblemRed) { changes.remove(item) }
                } else SmallAction(Icons.Outlined.EditNote, "Fix $first's worked hours", Ink) { changes.fix(item) }
            }
            words.text != null || words.detail != null -> Column(horizontalAlignment = Alignment.End) {
                if (words.text != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (words.pulse) PulseDot(wordColor) else if (words.icon != null) Icon(words.icon, null, Modifier.size(12.dp), tint = wordColor)
                    Text(words.text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = wordColor, maxLines = 1)
                }
                if (words.detail != null) Text(words.detail, fontFamily = Inter(), fontSize = 10.5.sp, color = ink.muted, maxLines = 1)
            }
        }
    }
}

/** A small square button in a row (shown while the row is pointed at). */
@Composable
private fun SmallAction(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(Color.White)
            .border(1.dp, if (hovered) tint.copy(alpha = 0.5f) else Line, RoundedCornerShape(7.dp))
            .hoverable(hover).clickable(onClick = onClick),
        Alignment.Center
    ) { Icon(icon, description, Modifier.size(15.dp), tint = tint) }
}

/** How a day opens whole and closes again, and how the week slides with it. */
private val OpenSpec = tween<Float>(480, easing = FastOutSlowInEasing)

/**
 * A day just opened whole: a light green wash and a 2 dp green line round it, drawn in two parts so heading and column read as
 * one frame ([top]: the heading's top and sides; else the column's sides and foot). [share] fades it.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.openedFrame(share: Float, top: Boolean) {
    drawRect(Kit.Green.copy(alpha = 0.06f * share))
    val line = Kit.Green.copy(alpha = 0.85f * share)
    val w = 2.dp.toPx()
    drawRect(line, Offset.Zero, Size(w, size.height))
    drawRect(line, Offset(size.width - w, 0f), Size(w, size.height))
    if (top) drawRect(line, Offset.Zero, Size(size.width, w)) else drawRect(line, Offset(0f, size.height - w), Size(size.width, w))
}

/** A day wider than the cap: [open] = shown whole; [toggle] opens it whole or puts the cap back. */
internal class DayWhole(val open: Boolean, val toggle: () -> Unit)

/**
 * A day's Expand (›, shown whole) or Shrink (‹, back to its scrolling width): a slim tab growing out of the day's right edge,
 * rounded only on the side facing the day, a soft shadow; green with a white arrow while pointed at, its word in a tooltip.
 */
@Composable
private fun ExpandArrow(whole: DayWhole, modifier: Modifier) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val shape = RoundedCornerShape(topStart = 9.dp, bottomStart = 9.dp)
    val word = if (whole.open) "Shrink" else "Expand"
    Box(modifier) {
        com.saporini.mobile_desktop.core.ui.HoverTooltip(word) {
            Box(
                Modifier.size(width = 18.dp, height = 46.dp).shadow(if (hovered) 4.dp else 2.dp, shape, ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.16f))
                    .clip(shape).background(if (hovered) Kit.Green else Color.White)
                    .drawBehind {
                        // Its line on the three sides that stand out; the right one sits on the day's edge.
                        if (!hovered) {
                            val w = 1.dp.toPx(); val r = 9.dp.toPx()
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width, w / 2); lineTo(r, w / 2)
                                quadraticTo(w / 2, w / 2, w / 2, r)
                                lineTo(w / 2, size.height - r)
                                quadraticTo(w / 2, size.height - w / 2, r, size.height - w / 2)
                                lineTo(size.width, size.height - w / 2)
                            }
                            drawPath(path, LineHover, style = Stroke(w))
                        }
                    }
                    .hoverable(hover).clickable(onClick = whole.toggle),
                Alignment.Center
            ) {
                Icon(if (whole.open) Icons.Outlined.ChevronLeft else Icons.Outlined.ChevronRight, word,
                    Modifier.size(16.dp).offset(x = 1.dp), tint = if (hovered) Color.White else Kit.Ink.copy(alpha = 0.7f))
            }
        }
    }
}

/** A day's + (someone at their own hours that day): a soft green circle, a little stronger under the mouse. */
@Composable
private fun AddDayButton(onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(Kit.Green.copy(alpha = if (hovered) 0.18f else 0.09f)).hoverable(hover).clickable(onClick = onClick),
        Alignment.Center
    ) { Icon(Icons.Outlined.Add, "Add someone on this day", Modifier.size(17.dp), tint = Kit.Green) }
}

/** The card's foot: Add someone. */
@Composable
private fun AddRow(ink: CardInk, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(40.dp).background(if (hovered) ink.addHover else Color.Transparent)
            .hoverable(hover).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(Icons.Outlined.PersonAddAlt, null, Modifier.size(17.dp), tint = ink.add)
        Text("Add someone", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = ink.add, maxLines = 1)
    }
}

/**
 * Someone working outside the shifts (user, 2026-12-03: "someone works from 10 a.m. to 8 p.m.: put it there as separate"; then
 * "it takes so much space, it should take so little; if I expand it, it opens another form"; then "when it's separate, make it look
 * better"), in the slim lane at the end of the day: a narrow white card from their start to their end. Their face and first name
 * on top, the start under them, a thin line down the card to the end time at its foot, so the card reads as their hours; while
 * they work the line is green down to now with a dot there. The frame says something only when it must: green on now, amber not
 * in yet, red to check. A click opens their shift.
 */
@Composable
private fun OwnCard(own: Own, team: Color, zone: TimeZone, now: Instant, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val item = own.item
    val look = lookOf(item, now)
    val shape = RoundedCornerShape(10.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val live = look == ShiftLook.ON_DUTY || look == ShiftLook.ON_BREAK
    val startAt = item.start?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val endAt = (item.scheduledEnd ?: item.endedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() }
    // How far through their hours they are, while they work.
    val progress = if (live && startAt != null && endAt != null && endAt > startAt)
        ((now - startAt).inWholeSeconds.toFloat() / (endAt - startAt).inWholeSeconds).coerceIn(0f, 1f) else null
    val done = look == ShiftLook.WORKED
    // The frame is the person's own colour (`OwnPalette`); the background says how it's going: green on now, amber not in yet, light red to check, white otherwise.
    val fill = when (look) {
        ShiftLook.ON_DUTY, ShiftLook.ON_BREAK -> NowFill
        ShiftLook.LATE -> LateFill
        ShiftLook.NO_CLOCK_IN, ShiftLook.MISSED -> ProblemFill
        else -> Color.White
    }
    Column(
        modifier.shadow(if (hovered) 4.dp else 1.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.09f))
            .clip(shape).background(fill)
            .border(if (hovered) 2.dp else 1.5.dp, team.copy(alpha = if (look == ShiftLook.CANCELLED) 0.4f else 1f), shape)
            .hoverable(hover).clickable(onClick = onClick).padding(start = 3.dp, end = 3.dp, top = 7.dp, bottom = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(24.dp).alpha(if (done) 0.75f else 1f)) {
            ShiftAvatar(item.userName, 24.dp)
            if (look == ShiftLook.ON_DUTY) Box(Modifier.align(Alignment.BottomEnd).size(9.dp).clip(CircleShape).background(Color.White).padding(1.5.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(OnGreen))
            }
        }
        Text(item.userName.substringBefore(' '), Modifier.padding(top = 4.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.sp,
            color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val start = item.start.clock(zone)
        val end = (item.scheduledEnd ?: item.endedAt).clock(zone)
        when {
            // Tall enough for the line: the start on top, the end at the foot.
            height >= 130.dp -> {
                Text(start, Modifier.padding(top = 1.dp), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 9.5.sp, color = Muted, maxLines = 1)
                Box(Modifier.weight(1f).width(12.dp).padding(vertical = 5.dp).drawBehind {
                    val x = size.width / 2
                    val w = 2.dp.toPx()
                    drawLine(Line, Offset(x, 0f), Offset(x, size.height), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    if (progress != null) {
                        val yNow = size.height * progress
                        drawLine(Kit.Green, Offset(x, 0f), Offset(x, yNow), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        drawCircle(Color.White, 5.dp.toPx(), Offset(x, yNow))
                        drawCircle(Kit.Green, 3.5.dp.toPx(), Offset(x, yNow))
                    }
                })
                Text(end, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp, color = if (live) Ink else Muted, maxLines = 1)
            }
            height >= 96.dp -> Text("$start\n$end", Modifier.padding(top = 2.dp), fontFamily = Inter(), fontWeight = FontWeight.Medium,
                fontSize = 9.5.sp, lineHeight = 12.sp, color = Muted, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
