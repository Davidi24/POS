package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material.icons.outlined.Today
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.admin.inventory.ui.PhoneControlHeight
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.OverviewTabs
import com.saporini.mobile_desktop.core.components.RefreshButton
import com.saporini.mobile_desktop.core.components.SearchField
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.*

// Admin Hub → Shifts, Week and By person on a computer (user, 2026-12-03, from a calendar picture: "follow this layout only, not
// how the calendar looks; put some filters under the calendar"): a top bar with the week and the page's buttons; on the
// left a small month with the shown week as a green band, and the filters under it; on the right the calendar in its card, with
// its dates, Today and the arrows on top. Since 2026-12-06 the Month uses the same page on a computer (same top bar, same card
// top; the left column slides away and its search and filters move into the card's top); phones and tablets keep CalendarBar.

/** The three ways to see the schedule. */
// The switch shows them in this order (user, 2026-12-07: "By person, Week, Month, Year"; 2026-12-10: "add Day, it opens only
// one specific day").
internal enum class ShiftView(val label: String) {
    PERSON("By person"), DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year");

    /** On a phone's switch: five don't fit "By person", so it says "Person". */
    val short: String get() = if (this == PERSON) "Person" else label
}

/** By person | Day | Week | Month | Year. */
internal val ViewSwitchWidth = 470.dp

/** The left column's width. */
internal val ShiftSidebarWidth = 288.dp

private val CardShape = RoundedCornerShape(12.dp)
private val RowHover = Color(0xFFF4F6F3)

/**
 * The top bar: which week it is on the left, the page's buttons on the right (user, 2026-12-03: "the top bar is for important
 * things, like Plan shifts"; the week's figures were taken out). [actions] gets true where only icons fit.
 */
@Composable
internal fun WeekHeader(title: String, sub: String, view: ShiftView, onView: (ShiftView) -> Unit, actions: @Composable (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The buttons keep their words only while the title, the switch and they fit on one line.
        val roomy = maxWidth >= 1180.dp
        // Week | By person | Month in the middle of the page (user, 2026-12-07: "send this one the center"): the title and the
        // buttons get the same room on each side, so the switch stays put whatever the title says.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 16.dp)) {
                // Fades from "This week" to "This month" when the view changes, instead of jumping.
                Crossfade(title to sub, animationSpec = tween(200)) { (t, s) ->
                    Row {
                        Text(t, Modifier.alignByBaseline(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 21.sp, letterSpacing = (-0.3).sp,
                            color = Kit.Ink, maxLines = 1)
                        Text(s, Modifier.alignByBaseline().padding(start = 10.dp), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 13.sp,
                            color = Kit.Muted, maxLines = 1)
                    }
                }
            }
            OverviewTabs(ShiftView.entries.map { it.label }, view.label, { picked -> onView(ShiftView.entries.first { it.label == picked }) },
                Modifier.width(ViewSwitchWidth), height = PhoneControlHeight)
            Box(Modifier.weight(1f).padding(start = 16.dp), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions(!roomy) }
            }
        }
    }
}

/**
 * The small month on the left. The week on the calendar is a green band (the page's one bold thing), the chosen day a white
 * circle in it, today a ring (green, white inside the band); a click on any day shows its week. The arrows only turn the small
 * month; the calendar stays where it is.
 */
@Composable
internal fun MiniMonth(
    anchor: LocalDate, weekStart: LocalDate, today: LocalDate, selected: LocalDate? = null, onWeek: (LocalDate) -> Unit = {},
    // "Current": back to today and the shift on now, as when Shifts opens; the small month turns back to this month too.
    onCurrent: (() -> Unit)? = null, onPick: (LocalDate) -> Unit
) {
    var month by remember(anchor.year, anchor.month) { mutableStateOf(LocalDate(anchor.year, anchor.month, 1)) }
    val first = month.weekStart()
    val last = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    val weeks = generateSequence(first) { it.plus(DatePeriod(days = 7)) }.takeWhile { it <= last }.toList()
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = if (onCurrent != null) 8.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}", Modifier.weight(1f).padding(start = 4.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Kit.Ink, maxLines = 1)
                SmallArrow(Icons.Outlined.ChevronLeft, "Previous month") { month = month.minus(DatePeriod(months = 1)) }
                SmallArrow(Icons.Outlined.ChevronRight, "Next month") { month = month.plus(DatePeriod(months = 1)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(WeekNumberWidth))
                listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { d ->
                    Text(d, Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = Kit.Faint)
                }
            }
            Spacer(Modifier.height(4.dp))
            weeks.forEach { monday -> WeekLine(monday, month, monday == weekStart, today, selected, onWeek, onPick) }
            // "Current" under the dates, at the right, like the date picker's Today (user, 2026-12-09: "the dot is bad, just put
            // Current under the dates, like here"; it was a pill, then a dot between the arrows).
            if (onCurrent != null) {
                Spacer(Modifier.height(4.dp))
                Text("Current",
                    Modifier.align(Alignment.End).clip(RoundedCornerShape(6.dp))
                        .clickable { month = LocalDate(today.year, today.month, 1); onCurrent() }.padding(horizontal = 8.dp, vertical = 4.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
            }
        }
    }
}

private val WeekNumberWidth = 24.dp

@Composable
private fun WeekLine(monday: LocalDate, month: LocalDate, shown: Boolean, today: LocalDate, selected: LocalDate?, onWeek: (LocalDate) -> Unit, onPick: (LocalDate) -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(36.dp).padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp))
            .background(when { shown -> Kit.Green; hovered -> Kit.GreenSoft; else -> Color.Transparent }).hoverable(hover),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The week's number picks its Monday, so the week opens from its start (user, 2026-12-07: "if I click the week, the Monday
        // is at the left and the selected one is Monday").
        Box(Modifier.width(WeekNumberWidth).fillMaxHeight().clickable { onWeek(monday) }, Alignment.Center) {
            Text("${weekNumber(monday)}", textAlign = TextAlign.Center, fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp, color = if (shown) Color.White.copy(alpha = 0.7f) else Kit.Faint, maxLines = 1)
        }
        (0..6).forEach { i ->
            val day = monday.plus(DatePeriod(days = i))
            val inMonth = day.month == month.month
            val isToday = day == today
            // The day the calendar is on (user, 2026-12-09: "make it clear which date is selected, like 17; leave 9, today, as
            // it is"): a white circle with a green number inside the band. Today stays a ring: green outside the band, white in it.
            val isChosen = shown && day == selected
            Box(Modifier.weight(1f).fillMaxHeight().clickable { onPick(day) }, Alignment.Center) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape)
                        .background(if (isChosen) Color.White else Color.Transparent)
                        .then(when {
                            isToday && isChosen -> Modifier.border(1.5.dp, Kit.Green, CircleShape)
                            isToday -> Modifier.border(1.5.dp, if (shown) Color.White else Kit.Green, CircleShape)
                            else -> Modifier
                        }),
                    Alignment.Center
                ) {
                    Text(
                        "${day.day}", fontFamily = Inter(), fontWeight = if (isToday || shown) FontWeight.Bold else FontWeight.Medium, fontSize = 12.5.sp,
                        color = when {
                            isChosen -> Kit.Green
                            isToday -> if (shown) Color.White else Kit.Green
                            shown -> if (inMonth) Color.White else Color.White.copy(alpha = 0.6f)
                            !inMonth -> Kit.Faint.copy(alpha = 0.7f)
                            else -> Kit.Ink
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallArrow(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, description, Modifier.size(18.dp), tint = Kit.Muted)
    }
}

/** A team in the filters: its tick, name and how many people. */
internal class TeamChoice(val key: String, val label: String, val color: Color, val count: Int)

/** The filters under the small month: search, teams as ticks (all ticked = everyone), what to show, and the usual shift times. */
@Composable
internal fun ShiftFiltersCard(
    query: String, onQuery: (String) -> Unit,
    teams: List<TeamChoice>, chosen: Set<String>, onTeams: (Set<String>) -> Unit,
    show: ShiftShow, counts: Map<ShiftShow, Int>, onShow: (ShiftShow) -> Unit,
    canPlanTimes: Boolean, onTimes: () -> Unit
) {
    val active = query.isNotBlank() || chosen.isNotEmpty() || show != ShiftShow.ALL
    Surface(Modifier.fillMaxWidth(), shape = CardShape, color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Filters", Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Kit.Ink, maxLines = 1)
                if (active) Text("Clear all",
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable { onQuery(""); onTeams(emptySet()); onShow(ShiftShow.ALL) }.padding(horizontal = 6.dp, vertical = 3.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
            }
            // The search sits in the calendar card's top now, beside the day (user, 2026-12-09); Clear all still empties it.
            if (teams.size > 1) {
                Heading("Team")
                teams.forEach { team ->
                    val on = chosen.isEmpty() || team.key in chosen
                    TeamLine(team, on, onToggle = {
                        val shown = if (chosen.isEmpty()) teams.mapTo(HashSet()) { it.key } else chosen.toHashSet()
                        if (on) shown.remove(team.key) else shown.add(team.key)
                        // Every team ticked is everyone; none ticked would hide everyone, so it means everyone again too.
                        onTeams(if (shown.size == teams.size || shown.isEmpty()) emptySet() else shown)
                    }, onOnly = { onTeams(setOf(team.key)) })
                }
            }
            Heading("Show")
            ShiftShow.entries.forEach { option ->
                ShowLine(option, show == option, counts[option] ?: 0) { onShow(option) }
            }
            if (canPlanTimes) {
                Box(Modifier.padding(top = 8.dp, bottom = 4.dp).fillMaxWidth().height(1.dp).background(Kit.Border))
                Row(
                    Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onTimes).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(17.dp), tint = Kit.Muted)
                    Text("Edit shift times", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Kit.Ink, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(start = 6.dp, top = 16.dp, bottom = 4.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp,
        color = Kit.Muted, maxLines = 1)
}

/** A team: a tick in its colour, the name, and on hover "Only" to see just that team. */
@Composable
private fun TeamLine(team: TeamChoice, on: Boolean, onToggle: () -> Unit, onOnly: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (hovered) RowHover else Color.Transparent)
            .hoverable(hover).clickable(onClick = onToggle).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(if (on) team.color else Color.White)
                .border(1.5.dp, if (on) team.color else Kit.Border, RoundedCornerShape(5.dp)),
            Alignment.Center
        ) { if (on) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White) }
        Text(team.label, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 13.sp,
            color = if (on) Kit.Ink else Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hovered) Text("Only", Modifier.clip(RoundedCornerShape(5.dp)).clickable(onClick = onOnly).padding(horizontal = 5.dp, vertical = 2.dp),
            fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
        else Text("${team.count}", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Kit.Faint, maxLines = 1)
    }
}

/** What to show: one choice, with its icon in its colour and how many shifts that week. */
@Composable
private fun ShowLine(option: ShiftShow, chosen: Boolean, count: Int, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp))
            .background(when { chosen -> Kit.GreenSoft; hovered -> RowHover; else -> Color.Transparent })
            .hoverable(hover).clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(18.dp), Alignment.Center) {
            Box(Modifier.size(16.dp).clip(CircleShape).border(1.5.dp, if (chosen) Kit.Green else Kit.Border, CircleShape), Alignment.Center) {
                if (chosen) Box(Modifier.size(8.dp).clip(CircleShape).background(Kit.Green))
            }
        }
        Icon(option.icon, null, Modifier.size(16.dp), tint = option.color)
        Text(option.label, Modifier.weight(1f), fontFamily = Inter(), fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium, fontSize = 13.sp,
            color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, color = if (count == 0) Kit.Faint.copy(alpha = 0.6f) else Kit.Faint, maxLines = 1)
    }
}

/**
 * The calendar card's top, the same for Week, By person and Month: the dates on the left (a month's opens a date picker), then
 * ‹ Today › and refresh on the right. [month] slides in [extras] before them: the month has no left column, so its search,
 * filters and shift times sit here (user, 2026-12-06: "show only what the week has up, put the others down").
 */
@Composable
internal fun CalendarCardTop(
    label: String, day: LocalDate, today: LocalDate, onPrevious: () -> Unit, onNext: () -> Unit,
    month: Boolean, anchor: LocalDate, onPick: (LocalDate) -> Unit, loading: Boolean, onRefresh: () -> Unit,
    // A month picked in the month picker (today in this month, else its 1st); no day is marked then.
    onPickMonth: (LocalDate) -> Unit = onPick,
    // Search staff, in every view (user, 2026-12-09: "add a search bar on the left, when I search a specific person").
    search: @Composable () -> Unit = {},
    // The year view: its title picks only a year (user, 2026-12-09: "here you only choose the year"), and instead of the search,
    // filters, day arrows and refresh ("it's just to send you to a month", "remove these in a year") the line holds the year's key
    // [yearKey] (user, 2026-12-09: "one line, not this much space for this").
    year: Boolean = false,
    yearKey: @Composable () -> Unit = {},
    extras: @Composable RowScope.() -> Unit
) {
    // As tall with or without the controls, so the top doesn't jump.
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).heightIn(min = PhoneControlHeight), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Crossfade(Triple(label, month, year), animationSpec = tween(200)) { (text, isMonth, isYear) ->
                if (isYear) PickerTitle(text, "Pick a year") { close ->
                    YearPicker(anchor.year, today.year) { y ->
                        // This year goes to today; another keeps the chosen day's date in that year (29 Feb → 28 Feb).
                        onPick(if (y == today.year) today else runCatching { LocalDate(y, day.month, day.day) }.getOrElse { LocalDate(y, day.month, 28) })
                        close()
                    }
                }
                // The month's title is words only: its month picker opens from the middle of ‹ day › (user, 2026-12-09: "this one no
                // need; if you click in the centre it opens like this").
                else CardTitle(text)
            }
        }
        // One group on the right that swaps as a whole (the old one fades out first, then the new one fades in while the width
        // follows), so the year's key and the tools never sit side by side mid-way and nothing gets squeezed.
        AnimatedContent(year, transitionSpec = {
            fadeIn(tween(220, delayMillis = 110)) togetherWith fadeOut(tween(100)) using
                SizeTransform(clip = false) { _, _ -> tween(320, easing = FastOutSlowInEasing) }
        }, contentAlignment = Alignment.CenterEnd, label = "card top") { isYear ->
            if (isYear) Box(Modifier.padding(start = 12.dp)) { yearKey() }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(start = 12.dp)) { search() }
                AnimatedVisibility(month, enter = fadeIn(tween(220, delayMillis = 80)) + expandHorizontally(tween(320), expandFrom = Alignment.End),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(tween(320), shrinkTowards = Alignment.End)) {
                    Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { extras() }
                }
                Spacer(Modifier.width(8.dp))
                // In the month the arrows move a month and the middle opens the month picker (user, 2026-12-09: "when you click next it
                // changes the month, and if you click in the centre it opens like this"): this month goes to today, another to its 1st,
                // then a day is picked on the calendar ("I only choose the month, then I select the day if I want").
                WeekStepper(day, today, onPrevious, onNext, byMonth = month, monthPicker = { close ->
                    MonthPicker(anchor, today) { first ->
                        onPickMonth(if (first.year == today.year && first.month == today.month) today else first)
                        close()
                    }
                })
                Spacer(Modifier.width(8.dp))
                RefreshButton(loading, onRefresh, size = PhoneControlHeight)
            }
        }
    }
}

/** The card's dates as words (Week and By person). */
@Composable
private fun CardTitle(text: String) {
    Text(text, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.2).sp, color = Kit.Ink,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A title that opens a picker: "December 2026 ▾" for the month, "2026 ▾" for the year. [picker] gets a way to close it. */
@Composable
private fun PickerTitle(text: String, description: String, picker: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.offset(x = (-6).dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.2).sp, color = Kit.Ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ExpandMore, description, Modifier.size(20.dp), tint = if (open) Kit.Green else Kit.Muted)
        }
        DropdownMenu(open, { open = false }, offset = DpOffset(0.dp, 6.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp) {
            picker { open = false }
        }
    }
}

private val MonthWords = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/**
 * Only months, in the year picker's look (user, 2026-12-09: "here I only choose the month"): ‹ year ›, the twelve months three a
 * row; the shown month filled green, this month ringed, "This month" under them. [onPick] gets the month's 1st.
 */
@Composable
private fun MonthPicker(shown: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var year by remember { mutableStateOf(shown.year) }
    Column(Modifier.width(264.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallArrow(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous year") { year -= 1 }
            Text("$year", Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = Inter(), fontWeight = FontWeight.Bold,
                fontSize = 13.sp, color = Kit.Ink, maxLines = 1)
            SmallArrow(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next year") { year += 1 }
        }
        Spacer(Modifier.height(8.dp))
        (0 until 4).forEach { row ->
            Row {
                (0 until 3).forEach { column ->
                    val number = row * 3 + column + 1
                    val chosen = year == shown.year && number == shown.month.number
                    val isThis = year == today.year && number == today.month.number
                    Box(Modifier.weight(1f).height(44.dp), Alignment.Center) {
                        Box(Modifier.size(width = 64.dp, height = 34.dp).clip(RoundedCornerShape(17.dp))
                            .background(if (chosen) Kit.Green else Color.Transparent)
                            .then(if (isThis && !chosen) Modifier.border(1.dp, Kit.Green, RoundedCornerShape(17.dp)) else Modifier)
                            .clickable { onPick(LocalDate(year, number, 1)) }, Alignment.Center) {
                            Text(MonthWords[number - 1], fontFamily = Inter(), fontWeight = if (chosen || isThis) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp,
                                color = when { chosen -> Color.White; isThis -> Kit.Green; else -> Kit.Ink }, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("This month", Modifier.align(Alignment.End).clip(RoundedCornerShape(6.dp)).clickable { onPick(LocalDate(today.year, today.month.number, 1)) }
            .padding(horizontal = 8.dp, vertical = 4.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
    }
}

/**
 * Only years, in the look of the date picker (user, 2026-12-09: "here you only choose the year"): nine at a time, three a row,
 * ‹ › for the nine before or after; the shown year filled green, this year ringed, "This year" under them.
 */
@Composable
private fun YearPicker(shown: Int, thisYear: Int, onPick: (Int) -> Unit) {
    var first by remember { mutableStateOf(shown - 4) }
    Column(Modifier.width(264.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallArrow(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Earlier years") { first -= 9 }
            Text("$first – ${first + 8}", Modifier.weight(1f), textAlign = TextAlign.Center, fontFamily = Inter(), fontWeight = FontWeight.Bold,
                fontSize = 13.sp, color = Kit.Ink, maxLines = 1)
            SmallArrow(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Later years") { first += 9 }
        }
        Spacer(Modifier.height(8.dp))
        (0 until 3).forEach { row ->
            Row {
                (0 until 3).forEach { column ->
                    val y = first + row * 3 + column
                    val chosen = y == shown
                    val isThis = y == thisYear
                    Box(Modifier.weight(1f).height(44.dp), Alignment.Center) {
                        Box(Modifier.size(width = 64.dp, height = 34.dp).clip(RoundedCornerShape(17.dp))
                            .background(if (chosen) Kit.Green else Color.Transparent)
                            .then(if (isThis && !chosen) Modifier.border(1.dp, Kit.Green, RoundedCornerShape(17.dp)) else Modifier)
                            .clickable { onPick(y) }, Alignment.Center) {
                            Text("$y", fontFamily = Inter(), fontWeight = if (chosen || isThis) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp,
                                color = when { chosen -> Color.White; isThis -> Kit.Green; else -> Kit.Ink }, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("This year", Modifier.align(Alignment.End).clip(RoundedCornerShape(6.dp)).clickable { onPick(thisYear) }.padding(horizontal = 8.dp, vertical = 4.dp),
            fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, maxLines = 1)
    }
}

/**
 * ‹ day › as one piece. The arrows move one day (user, 2026-12-07: "this changes by the day"); the middle names the day they're on
 * (user, 2026-12-07: "it stays Today all the time"): Today (green, with a dot), Tomorrow, Yesterday, else "Wed 9 Dec". The new name
 * slides in from the side you moved to, so a click reads as a step. The middle only names the day: going back to today is the
 * small month's green dot (user, 2026-12-09: "too wide; make it one button, not two", then "remove Today completely, no need").
 */
@Composable
private fun WeekStepper(
    day: LocalDate, today: LocalDate, onPrevious: () -> Unit, onNext: () -> Unit,
    // The month: the arrows say "month" and the middle opens [monthPicker].
    byMonth: Boolean = false, monthPicker: @Composable (close: () -> Unit) -> Unit = {}
) {
    val shape = RoundedCornerShape(10.dp)
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.height(PhoneControlHeight).clip(shape).background(Color.White).border(1.dp, Kit.Border, shape),
        verticalAlignment = Alignment.CenterVertically) {
        StepperCell(onPrevious, Modifier.width(36.dp)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, if (byMonth) "Previous month" else "Previous day", Modifier.size(20.dp), tint = Kit.Ink)
        }
        StepperLine()
        StepperCell(if (byMonth) ({ picking = true }) else null, Modifier.width(StepperDayWidth)) {
            if (byMonth) DropdownMenu(picking, { picking = false }, offset = DpOffset(0.dp, 6.dp), shape = RoundedCornerShape(12.dp),
                containerColor = Color.White, shadowElevation = 8.dp) { monthPicker { picking = false } }
            Box(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
                // In the month only the month shows, no date (user, 2026-12-09: "it only shows the month, not the date"), so the name
                // slides only when the month changes; this month in green with the dot, like today.
                val firstOfMonth = LocalDate(day.year, day.month, 1)
                val thisMonth = LocalDate(today.year, today.month, 1)
                AnimatedContent(if (byMonth) firstOfMonth else day, transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { w -> if (forward) w / 2 else -w / 2 } + fadeIn(tween(200, delayMillis = 40))) togetherWith
                        (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { w -> if (forward) -w / 2 else w / 2 } + fadeOut(tween(140)))
                }, contentAlignment = Alignment.Center) { shown ->
                    val now = if (byMonth) shown == thisMonth else shown == today
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (now) Box(Modifier.size(7.dp).clip(CircleShape).background(Kit.Green))
                        Text(if (byMonth) stepperMonthName(shown, today) else stepperDayName(shown, today), fontFamily = Inter(), fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp, color = if (now) Kit.Green else Kit.Ink, maxLines = 1)
                    }
                }
            }
        }
        StepperLine()
        StepperCell(onNext, Modifier.width(36.dp)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, if (byMonth) "Next month" else "Next day", Modifier.size(20.dp), tint = Kit.Ink)
        }
    }
}

/** Wide enough for the longest name ("Wed 30 Dec 2027"), so the arrows don't move as the name changes. */
private val StepperDayWidth = 114.dp

/** The day the arrows are on, in words: Today, Tomorrow, Yesterday, else "Wed 9 Dec" (with the year when it isn't this year's). */
private fun stepperDayName(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.plus(DatePeriod(days = 1)) -> "Tomorrow"
    today.minus(DatePeriod(days = 1)) -> "Yesterday"
    else -> "${day.weekdayShort()} ${day.shortDay()}" + if (day.year != today.year) " ${day.year}" else ""
}

/** The month the arrows are on: "December" this year, "January 2027" in another. */
private fun stepperMonthName(first: LocalDate, today: LocalDate): String =
    first.month.name.lowercase().replaceFirstChar { it.uppercase() } + if (first.year != today.year) " ${first.year}" else ""

/** One part of the stepper: tinted while pointed at; nothing to click when [onClick] is null. */
@Composable
private fun StepperCell(onClick: (() -> Unit)?, modifier: Modifier, content: @Composable () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.fillMaxHeight().background(if (hovered && onClick != null) RowHover else Color.Transparent)
            .then(if (onClick != null) Modifier.hoverable(hover).clickable(onClick = onClick) else Modifier).then(modifier),
        Alignment.Center
    ) { content() }
}

@Composable
private fun StepperLine() = Box(Modifier.width(1.dp).fillMaxHeight().background(Kit.Border))
