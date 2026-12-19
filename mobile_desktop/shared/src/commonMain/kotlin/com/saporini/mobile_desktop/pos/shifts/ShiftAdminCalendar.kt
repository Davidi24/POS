@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.launch
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import com.saporini.mobile_desktop.core.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.admin.inventory.ui.OptionGroup
import com.saporini.mobile_desktop.admin.inventory.ui.OptionLine
import com.saporini.mobile_desktop.admin.inventory.ui.PhoneControlHeight
import com.saporini.mobile_desktop.admin.inventory.ui.PhoneOptionsButton
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.BottomToast
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.OverviewEmpty
import com.saporini.mobile_desktop.core.components.OverviewTabs
import com.saporini.mobile_desktop.core.components.RefreshButton
import com.saporini.mobile_desktop.core.components.RightEdgeActionButton
import com.saporini.mobile_desktop.core.components.RightEdgeActionButtonHeight
import com.saporini.mobile_desktop.core.components.EdgeScrollbar
import com.saporini.mobile_desktop.core.components.SearchField
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.core.ui.ScreenSize
import com.saporini.mobile_desktop.pos.reservations.CompactDatePicker
import com.saporini.mobile_desktop.pos.reservations.ui.RestaurantTime
import kotlinx.coroutines.delay
import kotlinx.datetime.*
import kotlin.time.Clock
import kotlin.time.Instant

// Admin Hub → Shifts: the month calendar on a page that scrolls (the four summary cards were removed at the user's
// request). The calendar's bar has search on the left and the month, filters, shift times
// and refresh on the right. Clicking a day opens it (ShiftDayDialog): who works, edit / remove / fix hours, and adding
// people with the usual shift times. "Plan shifts" puts several people on several days. Everyone only sees people at
// their level or below (ShiftVisibility).

/** A day's width in a phone's month, which slides sideways: wide enough for faces and the part-of-day counts. */
private val PhoneMonthCell = 124.dp

/** Where today's week row and the page are on screen (top, height in px), to scroll to today when a month opens. */
private class TodayGlide {
    var row by mutableStateOf<Pair<Float, Int>?>(null)
    var view by mutableStateOf<Pair<Float, Int>?>(null)
    var done by mutableStateOf(false)
}

/** Opening the calendar glides down to today's week when it's below the fold, once per visit. */
@Composable
private fun GlideToToday(glide: TodayGlide, scroll: ScrollState) {
    val density = LocalDensity.current
    LaunchedEffect(glide.row != null, glide.view != null) {
        if (glide.done || glide.row == null || glide.view == null) return@LaunchedEffect
        delay(350)
        val (rowTop, rowHeight) = glide.row ?: return@LaunchedEffect
        val (viewTop, viewHeight) = glide.view ?: return@LaunchedEffect
        glide.done = true
        val bottom = rowTop - viewTop + rowHeight
        if (bottom > viewHeight) scroll.animateScrollTo((scroll.value + bottom - viewHeight + 24 * density.density).toInt(),
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
}

/**
 * The month. A phone gets the same month as a computer, sliding sideways (user, 2026-10-31: "same as on the PC, but I can
 * scroll"); it opens on today's column. A day opens the day window.
 */
@Composable
private fun MonthGrid(
    phone: Boolean, anchor: LocalDate, monthDays: List<LocalDate>, shown: List<ShiftItem>, zone: TimeZone, today: LocalDate, now: Instant, canAdd: Boolean,
    glide: TodayGlide, onDay: (LocalDate) -> Unit, focus: LocalDate? = null,
    // Each person's team, for the day's team box (Managers 1, Waiters 5…); none = no box.
    teams: Map<String, StaffGroup> = emptyMap()
) {
    val onTodayRow: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = { if (!glide.done) glide.row = it.positionInRoot().y to it.size.height }
    if (phone) {
        val sideways = rememberScrollState()
        val cell = with(LocalDensity.current) { PhoneMonthCell.toPx() }
        val todayHere = today.year == anchor.year && today.month == anchor.month
        LaunchedEffect(anchor.month, todayHere) {
            if (todayHere) sideways.scrollTo(((today.dayOfWeek.ordinal - 1).coerceAtLeast(0) * cell).toInt())
        }
        Box(Modifier.fillMaxWidth().horizontalScroll(sideways)) {
            Box(Modifier.width(PhoneMonthCell * 7)) { MonthOverview(anchor, monthDays, shown, zone, today, now, canAdd, onDay = onDay, onTodayRow = onTodayRow, focus = focus, teams = teams) }
        }
    } else MonthOverview(anchor, monthDays, shown, zone, today, now, canAdd, onDay = onDay, onTodayRow = onTodayRow, focus = focus, teams = teams)
}

/** What the planner opens with (a usual shift picked from its card, too). */
private data class PlanRequest(val date: LocalDate, val template: String? = null)

@Composable
internal fun ShiftSchedule(
    state: ShiftState, model: ShiftScreenModel, size: ScreenSize, modifier: Modifier = Modifier, side: Dp = 22.dp, openDay: LocalDate? = null,
    startView: ShiftView = ShiftView.WEEK
) {
    // Week, by person or month (user, 2026-12-02: "a calendar I can see for a week and for a month"; 2026-12-03: "add another one
    // which is by person"); the week by default, opening on today (user, 2026-12-03). Week, By person and Day load the week.
    // Day (user, 2026-12-10: "when you click Day it opens only for a specific day"): the week's clock for the calendar's day
    // alone, across the card; the arrows move a day, the small month picks one. It's a week view in everything else.
    var viewName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startView.name) }
    val view = ShiftView.valueOf(viewName)
    val dayView = view == ShiftView.DAY
    val weekView = view == ShiftView.WEEK || view == ShiftView.PERSON || dayView
    val monthView = view == ShiftView.MONTH
    val yearView = view == ShiftView.YEAR
    LaunchedEffect(view) { if (state.monthView != monthView || state.yearView != yearView) model.date(state.date, monthView, yearView) }
    var query by remember { mutableStateOf("") }
    // The teams shown; none chosen = everyone.
    var teams by remember { mutableStateOf<Set<String>>(emptySet()) }
    var show by remember { mutableStateOf(ShiftShow.ALL) }
    var selectedItem by remember { mutableStateOf<ShiftItem?>(null) }
    var editorItem by remember { mutableStateOf<ShiftItem?>(null) }
    var correcting by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<PlanRequest?>(null) }
    var editTimes by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<String, ShiftItem?>?>(null) }
    var dayOpen by remember { mutableStateOf(openDay) }
    var localMessage by remember { mutableStateOf<String?>(null) }
    val glide = remember { TodayGlide() }
    // On-duty marks and "late" move on by themselves.
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Clock.System.now() } }

    // While another range loads (a view switch, the arrows) the last one stays on screen instead of a spinner (user,
    // 2026-12-06: "make it smooth from week to month"); the new shifts fill in when they come.
    val kept = remember { arrayOfNulls<ShiftBoard>(1) }
    if (state.board != null) kept[0] = state.board
    val board = state.board ?: kept[0]?.takeIf { state.loading }
    // The restaurant's time zone, also from the range kept on screen while the next one loads.
    val zone = board?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: state.zone
    val today = now.toLocalDateTime(zone).date
    val anchor = state.date
    val monthFirst = LocalDate(anchor.year, anchor.month, 1)
    // A month's grid: whole weeks from the Monday before its 1st to the week of its last day.
    fun monthDaysOf(first: LocalDate) = (0..41).map { first.weekStart().plus(DatePeriod(days = it)) }.let { days ->
        days.take((days.indexOfLast { it.month == first.month } / 7 + 1) * 7)
    }
    val monthDays = monthDaysOf(monthFirst)
    val weekDays = (0..6).map { state.weekStart.plus(DatePeriod(days = it)) }
    val yearDays = remember(anchor.year) {
        generateSequence(LocalDate(anchor.year, 1, 1)) { it.plus(DatePeriod(days = 1)) }.takeWhile { it.year == anchor.year }.toList()
    }
    val periodDays = when { dayView -> listOf(state.date); weekView -> weekDays; yearView -> yearDays; else -> monthDays.filter { it.month == anchor.month } }
    // The day the arrows mark is the calendar's own date, in every view (user, 2026-12-07: "if I choose a specific week and move to
    // month or year, it removes that filter; when I come back to week it starts from the beginning"): moving it in Month or Year
    // and going back to Week shows that day's week. It used to live only on the screen, so Week went back to the model's date.
    val selectedDay = state.date
    // A week's number clicked in the small month: its Monday is picked and slides to the left edge, also when it already was picked.
    var reveal by remember { mutableStateOf(0) }
    // "Current" in the small month (user, 2026-12-09: "a small button that sends to the current shift right now, as when it's
    // opened the first time"): the calendar goes to today, and once today's week is on screen and loaded the views run their
    // opening glide again (`currentGlide`), so they never glide over the week that was there before.
    var currentAsked by remember { mutableStateOf(0) }
    var currentGlide by remember { mutableStateOf(0) }
    LaunchedEffect(currentAsked, selectedDay, today, state.loading) {
        if (currentAsked != currentGlide && selectedDay == today && !state.loading) currentGlide = currentAsked
    }

    // Everyone this person may see: themselves and people at their level or below.
    // MOCK (step 7): a made-up team beside the real one, with every case of the twelve decisions on today and the days around it.
    SideEffect { ShiftMock.zone = zone }
    val mockOn = ShiftMock.on && board != null
    val rawItems = board?.items.orEmpty() + if (mockOn) ShiftMock.adminItems(zone) else emptyList()
    val mockStaff = if (mockOn) ShiftMock.staff else emptyList()
    val knownStaff = (board?.staff.orEmpty() + mockStaff + rawItems.map { ShiftStaff(it.userId, it.userName) }).distinctBy { it.id }
        .filter { it.id == state.userId || ShiftVisibility.canSee(state.viewerRank, it.roles) }
    val visibleIds = knownStaff.mapTo(HashSet()) { it.id }
    // Each person's team, for the month's team box.
    val teamOf = knownStaff.associate { it.id to staffGroupOf(it.roles) }
    val all = rawItems.filter { it.userId in visibleIds }
    val periodItems = all.filter { it.start.localDate(zone) in periodDays }
    val groups = knownStaff.groupBy { staffGroupOf(it.roles) }.toList().sortedWith(compareBy({ it.first.order }, { it.first.label }))
    val people = knownStaff
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .filter { teams.isEmpty() || staffGroupOf(it.roles).key in teams }
        .sortedWith(compareBy({ staffGroupOf(it.roles).order }, { it.name.lowercase() }))
    val peopleIds = people.mapTo(HashSet()) { it.id }
    val shown = all.filter { it.userId in peopleIds && show.matches(lookOf(it, now)) }
    val canAdd = state.canManage && !state.busy
    // Who can be put on a shift: the branch's roster the person may see.
    val roster = board?.staff.orEmpty().map { it.id }.toSet() + mockStaff.filterNot { it.name.contains("(removed)") }.map { it.id }
    val addable = knownStaff.filter { it.id in roster }

    // Whether the month and the year mark the calendar's day. Moving by month marks none (user, 2026-12-09: "when I click next
    // and it goes to the next month, no date is selected"): the date stays only so Week knows where to open; any other move marks it.
    var dayMarked by remember { mutableStateOf(true) }
    val markedDay = if (dayMarked) selectedDay else null
    fun go(date: LocalDate, mark: Boolean = true) {
        dayMarked = mark
        model.date(date, monthView, yearView)
    }
    // The page's scrolling, shared with the week so opening it glides down to the shift on now.
    val weekPage = remember { PageScroll(ScrollState(0)) }
    val pageScope = rememberCoroutineScope()
    // Year → a month (or a day in it): that month opens in Month, with the day marked (today when it's this month).
    fun openMonth(mark: LocalDate) {
        dayMarked = true
        model.date(mark, monthView = true, yearView = false)
        viewName = ShiftView.MONTH.name
        // While the card grows into the month, the page goes back up to where the month starts.
        if (weekPage.state.value > 0) pageScope.launch {
            weekPage.state.animateScrollTo(0, tween(MonthZoomMillis, easing = FastOutSlowInEasing))
        }
    }
    // The arrows move one day (user, 2026-12-07: "this changes by the day; when I click next it emphasises the next day"): each
    // view marks the day they're on, and the week or month turns when the day leaves it.
    fun stepDay(by: Int) = go(selectedDay.plus(DatePeriod(days = by)))
    // In the month the arrows move a month (user, 2026-12-09: "when you click next it changes the month") and mark no day; the
    // calendar's date goes to today in this month, else the month's 1st (where Week opens if you switch).
    fun monthStart(date: LocalDate) = if (date.year == today.year && date.month == today.month) today else date
    fun stepMonth(by: Int) = go(monthStart(LocalDate(selectedDay.year, selectedDay.month, 1).plus(DatePeriod(months = by))), mark = false)
    fun openPlan(date: LocalDate = if (today in periodDays) today else periodDays.first(), template: String? = null) {
        model.clearError(); selectedItem = null; plan = PlanRequest(date, template)
    }
    // One person on one day at [start]–[end] (a usual shift's times, or their own).
    fun addAt(person: ShiftStaff, date: LocalDate, start: LocalTime, end: LocalTime) {
        localMessage = null; model.clearError()
        val preview = planShifts(listOf(person), listOf(date), start, end, null, zone, all, now)
        when {
            preview.shifts.isNotEmpty() -> model.planMany(preview.shifts) {}
            preview.alreadyWorking.isNotEmpty() -> localMessage = "${person.name} already works then. Open that shift to change it."
            else -> localMessage = "That shift would already be over. Pick a later day."
        }
    }
    fun quickAdd(person: ShiftStaff, date: LocalDate, template: ShiftTemplate) = addAt(person, date, template.start, template.end)
    LaunchedEffect(board?.timezone) { RestaurantTime.use(board?.timezone) }
    val phone = size.isPhone

    val filterCount = (if (teams.isNotEmpty()) 1 else 0) + (if (show != ShiftShow.ALL) 1 else 0)
    val options: @Composable ColumnScope.(() -> Unit) -> Unit = { close ->
        OptionGroup("Team")
        OptionLine("Everyone", teams.isEmpty(), { teams = emptySet(); close() }, icon = Icons.Outlined.Groups, count = knownStaff.size)
        // A first pick shows only that team; then each one is added or taken away.
        groups.forEach { (g, members) ->
            OptionLine(g.label, g.key in teams, { teams = when { teams.isEmpty() -> setOf(g.key); g.key in teams -> teams - g.key; else -> teams + g.key } },
                icon = groupIcon(g), color = groupColor(g), count = members.size)
        }
        OptionGroup("Show")
        ShiftShow.entries.forEach { option ->
            OptionLine(option.label, show == option, { show = option; close() }, icon = option.icon, color = option.color,
                count = periodItems.count { option.matches(lookOf(it, now)) })
        }
        if (state.canManage) {
            OptionGroup("Planning")
            OptionLine("Edit shift times", false, { editTimes = true; close() }, icon = Icons.Outlined.Tune)
        }
    }

    // The page's buttons, at the end of the calendar's bar (user, 2026-12-03: "make only one nav bar"; the title row is gone, the
    // Admin Hub's bar already says Shifts). [iconsOnly]: where there's no room for their words, the less used ones keep only
    // their icon. MOCK (step 7): Hours.
    val actions: @Composable (Boolean) -> Unit = { iconsOnly ->
        if (ShiftMock.on && board != null) {
            // Preview cases is hidden for now (user, 2026-12-06: "remove preview for the moment"); PreviewCasesButton stays.
            if (state.canManage) {
                // To answer and Add worked hours, one button (user, 2026-12-03).
                HoursButton(height = PhoneControlHeight, compact = phone)
            }
        }
        if (canAdd && board != null) KitButton(if (phone) "Plan" else "Plan shifts", { openPlan() }, Modifier.height(PhoneControlHeight),
            icon = Icons.Outlined.EditCalendar, enabled = !state.busy)
    }

    // Days before today are records (user, 2026-12-03: "you only see the people who worked there"): with Show = All shifts, a past
    // day keeps only who worked (or is still on from the night before); the Show filter can still bring up missed ones. The month
    // shows the same (user, 2026-12-06: "so month and week show the same").
    val records = if (show != ShiftShow.ALL) shown else shown.filter { item ->
        val day = item.start.localDate(zone)
        day == null || day >= today || lookOf(item, now).let { it == ShiftLook.WORKED || it == ShiftLook.ON_DUTY || it == ShiftLook.ON_BREAK }
    }
    // The week on the clock, and the week by person (both used by the card and by the computer's layout below).
    // Change a shift's hours / fix its worked hours: the week's row buttons and By person's pencil open the same windows.
    val editShift: (ShiftItem) -> Unit = { item -> correcting = false; editorItem = item }
    val fixShift: (ShiftItem) -> Unit = { item ->
        if (ShiftMock.on) ShiftMock.open(ShiftWindow.Fix(item, forgot = item.facts()?.forgotClockOut == true))
        else { correcting = true; editorItem = item }
    }
    // The shifts a grid draws: now's, or (a view on its way out) the ones it had (see the calendar card below).
    val current = SlotShifts(records, all)
    // [fill]: the days share the card's width (Day: its one day across the card).
    val weekGrid: @Composable (List<LocalDate>, SlotShifts, Boolean) -> Unit = { days, slot, fill ->
        WeekSchedule(
            days, slot.records, slot.all, addable, planning = show == ShiftShow.ALL && query.isBlank() && teams.isEmpty(),
            zone, today, now, canAdd, phone, onDay = null, onOpen = { selectedItem = it },
            // The same windows as the day window's row buttons: change hours, remove (asks first), fix worked hours.
            onEdit = editShift,
            onRemove = { item -> pending = "cancel" to item },
            onFix = fixShift,
            // Change this shift: new hours for the people ticked, that day only (made-up shifts change on the device).
            onRetime = { people, day, start, end ->
                val (made, real) = people.partition { ShiftMock.isMock(it) }
                if (made.isNotEmpty()) {
                    ShiftMock.retime(made.mapTo(HashSet()) { it.id }, day, start, end, zone)
                    if (real.isEmpty()) ShiftMock.say(if (made.size == 1) "Shift saved." else "${made.size} shifts saved.")
                }
                if (real.isNotEmpty()) model.retime(real, { item ->
                    val (s, e) = retimed(item, day, start, end, zone)
                    ShiftSchedule(item.userId, s, e, item.notes, item.version)
                }) {}
            },
            // Day: its heading has nothing to pick (it is the day).
            page = weekPage, focus = selectedDay, reveal = reveal, current = currentGlide, onPickDay = if (fill) null else ({ go(it) }), fill = fill
        ) { person, day, start, end -> addAt(person, day, start, end) }
    }
    // By person: everyone who works that week, plus (no "Show" filter on) the rest of the rota, so they can be put on a day.
    // MOCK (step 7): the made-up team shares names with the demo staff; By person puts each such name on one row (the real one).
    val sameAs = if (mockOn) board?.staff.orEmpty().associateBy({ it.name }, { it.id }).let { real ->
        mockStaff.mapNotNull { m -> real[m.name]?.let { m.id to it } }.toMap()
    } else emptyMap()
    fun personItemsOf(recs: List<ShiftItem>) = if (sameAs.isEmpty()) recs else recs.map { item -> sameAs[item.userId]?.let { item.copy(userId = it) } ?: item }
    fun personRowsFor(days: List<LocalDate>, personItems: List<ShiftItem>): List<ShiftStaff> {
        val rotaIds = personItems.filter { it.start.localDate(zone) in days }.mapTo(HashSet()) { it.userId }
        return people.filter { it.id !in sameAs }
            .filter { it.id in rotaIds || (show == ShiftShow.ALL && it.id in roster && staffGroupOf(it.roles).usuallyOnRota()) }
    }
    val personGrid: @Composable (List<LocalDate>, SlotShifts) -> Unit = { days, slot ->
        // A made-up shift here carries the real person's id (see sameAs): the windows get the shift as it really is.
        val asItIs: (ShiftItem) -> ShiftItem = { item -> slot.records.firstOrNull { it.id == item.id } ?: item }
        val personItems = personItemsOf(slot.records)
        PersonWeek(days, personRowsFor(days, personItems), personItems, roster, zone, today, now, canAdd, phone, onDay = null, onOpen = { selectedItem = it },
            onEdit = { editShift(asItIs(it)) }, onFix = { fixShift(asItIs(it)) }, page = weekPage, focus = selectedDay, reveal = reveal, current = currentGlide,
            onPickDay = { go(it) }) { person, day, start, end ->
            addAt(person, day, start, end)
        }
    }

    // The year: every month small, a click opens one (user, 2026-12-07).
    // No filters there (user, 2026-12-09: "year has no filters, no need, it's just to send you to a month"), so it counts everyone,
    // whatever the other views are filtered by: shifts still to come, and on past days who worked.
    fun yearRecords(items: List<ShiftItem>) = items.filter { item ->
        val look = lookOf(item, now)
        val day = item.start.localDate(zone)
        look != ShiftLook.CANCELLED && (day == null || day >= today || look == ShiftLook.WORKED || look == ShiftLook.ON_DUTY || look == ShiftLook.ON_BREAK)
    }
    val yearGrid: @Composable (Int, SlotShifts, Boolean) -> Unit = { year, slot, key ->
        YearOverview(year, yearRecords(slot.all), zone, today, markedDay, showKey = key,
            onMonth = { first -> openMonth(if (today.year == first.year && today.month == first.month) today else first) })
    }

    val calendar: @Composable (Modifier) -> Unit = { m ->
        Surface(m, shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
            Column {
                CalendarBar(
                    size, label = when {
                        dayView -> "${selectedDay.weekdayShort()} ${selectedDay.shortDay()}"
                        weekView -> "${weekDays.first().shortDay()} – ${weekDays.last().shortDay()}"
                        yearView -> "${anchor.year}"
                        else -> monthLabel(anchor)
                    },
                    anchor = anchor, showToday = selectedDay != today,
                    onPrevious = { stepDay(-1) }, onNext = { stepDay(1) },
                    view = view, onView = { viewName = it.name },
                    onToday = { go(today) }, onPick = { go(it) },
                    query = query, onQuery = { query = it }, loading = state.loading, onRefresh = { model.clearError(); model.refresh() },
                    filters = filterCount, canPlanTimes = state.canManage, onTimes = { editTimes = true }, options = options,
                    onPlan = null, actions = actions, byDay = true, tools = !yearView
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Border))
                when (view) {
                    ShiftView.DAY -> weekGrid(listOf(selectedDay), current, true)
                    ShiftView.WEEK -> weekGrid(weekDays, current, false)
                    ShiftView.PERSON -> personGrid(weekDays, current)
                    ShiftView.MONTH -> MonthGrid(phone, anchor, monthDays, records, zone, today, now, canAdd, glide, onDay = { dayOpen = it }, focus = markedDay,
                        teams = teamOf)
                    ShiftView.YEAR -> yearGrid(anchor.year, current, true)
                }
            }
        }
    }

    // The computer's layout for Week and By person: the top bar's title, the filters' teams and counts.
    val weeksAway = ((state.weekStart.toEpochDays() - today.weekStart().toEpochDays()) / 7).toInt()
    val weekNo = weekNumber(state.weekStart)
    val monthsAway = (anchor.year - today.year) * 12 + (anchor.month.ordinal - today.month.ordinal)
    val firstWeekNo = weekNumber(monthDays.first())
    val lastWeekNo = weekNumber(monthDays[monthDays.size - 7])
    val monthName = anchor.month.name.lowercase().replaceFirstChar { it.uppercase() }
    val yearsAway = anchor.year - today.year
    val daysAway = (selectedDay.toEpochDays() - today.toEpochDays()).toInt()
    val headerTitle = when {
        dayView -> when (daysAway) { 0 -> "Today"; 1 -> "Tomorrow"; -1 -> "Yesterday"; else -> selectedDay.longDay() }
        weekView -> when (weeksAway) { 0 -> "This week"; 1 -> "Next week"; -1 -> "Last week"; else -> "Week $weekNo" }
        yearView -> when (yearsAway) { 0 -> "This year"; 1 -> "Next year"; -1 -> "Last year"; else -> "${anchor.year}" }
        else -> when (monthsAway) { 0 -> "This month"; 1 -> "Next month"; -1 -> "Last month"; else -> monthName }
    }
    val headerSub = when {
        dayView -> when {
            daysAway in -1..1 -> selectedDay.longDay()
            daysAway > 0 -> "In $daysAway days"
            else -> "${-daysAway} days ago"
        }
        weekView -> when {
            weeksAway in -1..1 -> "Week $weekNo"
            weeksAway > 0 -> "In $weeksAway weeks"
            else -> "${-weeksAway} weeks ago"
        }
        yearView -> when {
            yearsAway in -1..1 -> "${anchor.year}"
            yearsAway > 0 -> "In $yearsAway years"
            else -> "${-yearsAway} years ago"
        }
        else -> when {
            monthsAway in -1..1 -> "Weeks $firstWeekNo – $lastWeekNo"
            monthsAway > 0 -> "In $monthsAway months"
            else -> "${-monthsAway} months ago"
        }
    }
    val teamChoices = groups.map { (g, members) -> TeamChoice(g.key, g.label, groupColor(g), members.size) }
    val showCounts = ShiftShow.entries.associateWith { option -> periodItems.count { option.matches(lookOf(it, now)) } }

    // Where the page's scrolling area is in the window, and the left column's height and shift (see the Row below).
    val pageTop = remember { mutableFloatStateOf(0f) }
    val pageHeight = remember { mutableFloatStateOf(0f) }
    val sideHeight = remember { mutableFloatStateOf(0f) }
    val sideShift = remember { mutableFloatStateOf(0f) }
    val sideGapPx = with(LocalDensity.current) { 12.dp.toPx() }
    Column(modifier.fillMaxSize()) {
    // Preview cases → "Open today's day window".
    val jumpToday = ShiftMock.openTodayInCalendar
    LaunchedEffect(jumpToday, board != null) {
        if (!jumpToday || board == null) return@LaunchedEffect
        ShiftMock.openTodayInCalendar = false
        val target = today.plus(DatePeriod(days = ShiftMock.openDayOffset))
        ShiftMock.openDayOffset = 0
        if (target !in periodDays) go(target)
        dayOpen = target
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        // A computer: the top bar, then the small month and filters on the left (Week and By person), the calendar on the right.
        // The Month uses the same page (user, 2026-12-06): the left column slides away and its search and filters move into the
        // card's top, so switching views only changes what has to change.
        val wide = !phone && maxWidth >= 1100.dp
        when {
            !state.ready || !state.canRead -> StatePage(Modifier.padding(horizontal = side), "No access to shifts", "Your account needs a restaurant, a branch and “View Shifts”.", Icons.Outlined.Lock)
            wide && (board != null || state.loading) -> Box(Modifier.fillMaxSize().onGloballyPositioned {
                if (!glide.done) glide.view = it.positionInRoot().y to it.size.height
                pageTop.floatValue = it.positionInWindow().y
                pageHeight.floatValue = it.size.height.toFloat()
            }) {
                val scroll = weekPage.state
                GlideToToday(glide, scroll)
                Column(Modifier.fillMaxSize().verticalScroll(scroll).onGloballyPositioned { weekPage.content = it }.padding(start = side, end = side, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    WeekHeader(headerTitle, headerSub, view, { viewName = it.name }, actions = actions)
                    Row(Modifier.fillMaxWidth().onGloballyPositioned { c ->
                        // The left column stays in view while the board scrolls (user, 2026-12-09: "the calendar on the left
                        // always stays there unless you scroll it yourself; it's separate, it doesn't scroll with the board"): it
                        // goes up with the page's top until it reaches the window's top, then stays (never past the board's foot).
                        val rowTop = c.positionInWindow().y - pageTop.floatValue
                        sideShift.floatValue = (sideGapPx - rowTop).coerceIn(0f, (c.size.height - sideHeight.floatValue).coerceAtLeast(0f))
                    }) {
                        AnimatedVisibility(weekView, enter = fadeIn(tween(220, delayMillis = 80)) + expandHorizontally(tween(320), expandFrom = Alignment.Start),
                            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(320), shrinkTowards = Alignment.Start)) {
                            // Taller than the window: it scrolls on its own (a thin bar in the gap beside it).
                            val sideScroll = rememberScrollState()
                            val most = with(LocalDensity.current) { (pageHeight.floatValue - sideGapPx * 2).coerceAtLeast(200f).toDp() }
                            Box(Modifier.padding(end = 16.dp).width(ShiftSidebarWidth).heightIn(max = most)
                                .graphicsLayer { translationY = sideShift.floatValue }
                                .onGloballyPositioned { sideHeight.floatValue = it.size.height.toFloat() }) {
                                Column(Modifier.verticalScroll(sideScroll), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    MiniMonth(anchor, state.weekStart, today, selected = selectedDay, onWeek = { go(it); reveal++ },
                                        onCurrent = { go(today); currentAsked++ }) { go(it) }
                                    ShiftFiltersCard(query, { query = it }, teamChoices, teams, { teams = it }, show, showCounts, { show = it },
                                        canPlanTimes = state.canManage, onTimes = { editTimes = true })
                                }
                                Box(Modifier.matchParentSize().offset(x = 12.dp)) { SlimBar(sideScroll, Modifier.align(Alignment.CenterEnd)) }
                            }
                        }
                        Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
                            Column {
                                CalendarCardTop(
                                    when {
                                        dayView -> "${selectedDay.longDay()} ${selectedDay.year}"
                                        weekView -> "${weekDays.first().shortDay()} – ${weekDays.last().shortDay()} ${weekDays.last().year}"
                                        yearView -> "${anchor.year}"
                                        else -> monthLabel(anchor)
                                    },
                                    day = selectedDay, today = today,
                                    onPrevious = { if (monthView) stepMonth(-1) else stepDay(-1) }, onNext = { if (monthView) stepMonth(1) else stepDay(1) },
                                    month = !weekView, anchor = anchor, onPick = { go(it) }, onPickMonth = { go(it, mark = false) },
                                    loading = state.loading, onRefresh = { model.clearError(); model.refresh() },
                                    search = { SearchField(query, { query = it }, Modifier.width(220.dp), placeholder = "Search staff", height = PhoneControlHeight) },
                                    year = yearView, yearKey = { YearHeatKey() }
                                ) {
                                    PhoneOptionsButton(Icons.Outlined.FilterList, "Filters", filterCount, options)
                                    if (state.canManage) BarSquare(Icons.Outlined.Tune, "Edit shift times", { editTimes = true })
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Border))
                                // Another view fades in, the card's height following. A step into another week, month or year slides
                                // the calendar the way the arrows went (user, 2026-12-07: "a better animation so I understand the day
                                // is changing").
                                val shownPeriod = ShownPeriod(view, when { dayView -> selectedDay; weekView -> state.weekStart; yearView -> LocalDate(anchor.year, 1, 1); else -> monthFirst })
                                SharedTransitionLayout {
                                AnimatedContent(shownPeriod, transitionSpec = {
                                    val zooming = setOf(initialState.view, targetState.view) == setOf(ShiftView.YEAR, ShiftView.MONTH)
                                    if (zooming)
                                        // Year ↔ month: the month card grows into the month (or back); the rest only fades.
                                        fadeIn(tween(300, delayMillis = 120)) togetherWith fadeOut(tween(200)) using
                                            SizeTransform(clip = true) { _, _ -> tween(MonthZoomMillis, easing = FastOutSlowInEasing) }
                                    else if (initialState.view != targetState.view)
                                        fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = true) { _, _ -> tween(320) }
                                    else {
                                        val forward = targetState.start > initialState.start
                                        (slideInHorizontally(tween(360, easing = FastOutSlowInEasing)) { w -> if (forward) w / 3 else -w / 3 } +
                                            fadeIn(tween(260, delayMillis = 60))) togetherWith
                                            (slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> if (forward) -w / 3 else w / 3 } +
                                                fadeOut(tween(180))) using SizeTransform(clip = true) { _, _ -> tween(320) }
                                    }
                                }) { shown ->
                                  // A view on its way out keeps the shifts it had, so it doesn't empty while the next range comes in.
                                  val slotShifts = remember { arrayOf(current) }
                                  if (transition.targetState == EnterExitState.Visible) slotShifts[0] = current
                                  val slot = slotShifts[0]
                                  CompositionLocalProvider(LocalMonthZoom provides MonthZoom(this@SharedTransitionLayout, this@AnimatedContent)) {
                                    when {
                                        board == null -> Box(Modifier.fillMaxWidth().height(520.dp), Alignment.Center) {
                                            CircularProgressIndicator(Modifier.size(28.dp), color = Kit.Green, strokeWidth = 3.dp)
                                        }
                                        // Back to the year the month stays whole while it shrinks into its card (the card fades in on top).
                                        shown.view == ShiftView.MONTH -> Box(Modifier.monthZoom(shown.start).background(Color.White)) {
                                            MonthGrid(false, shown.start, monthDaysOf(shown.start), slot.records, zone, today, now, canAdd, glide,
                                                onDay = { dayOpen = it }, focus = markedDay, teams = teamOf)
                                        }
                                        shown.view == ShiftView.PERSON -> personGrid(weekOf(shown.start), slot)
                                        shown.view == ShiftView.YEAR -> yearGrid(shown.start.year, slot, false)
                                        shown.view == ShiftView.DAY -> weekGrid(listOf(shown.start), slot, true)
                                        else -> weekGrid(weekOf(shown.start), slot, false)
                                    }
                                  }
                                }
                                }
                            }
                        }
                    }
                }
                EdgeScrollbar(scroll)
            }
            board == null && state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = Kit.Green, strokeWidth = 3.dp) }
            board == null -> StatePage(Modifier.padding(horizontal = side), "Couldn't load the schedule", "Check the connection, then try again.", Icons.Outlined.CloudOff) {
                KitButton("Try again", { model.clearError(); model.refresh() }, icon = Icons.Outlined.Refresh)
            }
            // The whole page scrolls: the calendar is as tall as it needs to be.
            else -> Box(Modifier.fillMaxSize().onGloballyPositioned { if (!glide.done) glide.view = it.positionInRoot().y to it.size.height }) {
                val scroll = weekPage.state
                GlideToToday(glide, scroll)
                Column(Modifier.fillMaxSize().verticalScroll(scroll).onGloballyPositioned { weekPage.content = it }.padding(start = side, end = side, bottom = if (phone) 96.dp else 28.dp),
                    verticalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 16.dp)) {
                    calendar(Modifier.fillMaxWidth())
                }
                EdgeScrollbar(scroll)
            }
        }

    }
    }


    // Problems and "saved" pop up in the bottom-left corner; a dialog that is open shows its own problem.
    val dialogOpen = editorItem != null || pending != null || plan != null || dayOpen != null
    val toastMessage = localMessage?.takeIf { dayOpen == null }
    BottomToast(toastMessage ?: state.error?.takeIf { !dialogOpen } ?: state.notice, isError = toastMessage != null || (state.error != null && !dialogOpen)) {
        localMessage = null; model.clearError()
    }

    // A day of the month: everything about it in one place. The other dialogs open on top of it, so closing them comes back here.
    dayOpen?.takeIf { board != null }?.let { day ->
        ShiftDayDialog(
            day, periodDays.first(), periodDays.last(), today, now, zone, state, people = addable, items = all,
            message = (localMessage ?: state.error).takeIf { editorItem == null && pending == null && plan == null },
            onDay = { dayOpen = it }, onDismiss = { dayOpen = null; localMessage = null; model.clearError() },
            onOpen = { selectedItem = it },
            onEdit = { item -> correcting = false; editorItem = item },
            onRemove = { item -> pending = "cancel" to item },
            onAttendance = { item -> correcting = true; editorItem = item },
            onQuickAdd = { person, template -> quickAdd(person, day, template) },
            onAddAt = { person, start, end -> addAt(person, day, start, end) },
            onPlan = { openPlan(day) }
        )
    }
    selectedItem?.let { original ->
        val item = board?.items?.find { it.id == original.id } ?: original
        ShiftDetails(item, zone, state, now, onDismiss = { selectedItem = null },
            onEdit = { selectedItem = null; correcting = false; editorItem = item },
            onCorrect = { selectedItem = null; correcting = true; editorItem = item },
            onAction = { selectedItem = null; pending = it to item })
    }
    editorItem?.let { item ->
        ShiftEditor(state, item, correcting, item.start.localDate(zone) ?: anchor, item.userId,
            onDismiss = { if (!state.busy) editorItem = null },
            onSave = { request -> model.schedule(item.id, request) { editorItem = null } },
            onCorrect = { shift, request -> model.correct(shift, request) { editorItem = null } })
    }
    plan?.let { request ->
        // The made-up team shares names with the real demo staff: in the planner each name shows once, the real person
        // (user, 2026-12-09: people listed twice).
        val realNames = addable.filterNot { it.id.startsWith("mock-") }.map { it.name.trim().lowercase() }.toSet()
        PlanShiftsDialog(state, addable.filterNot { it.id.startsWith("mock-") && it.name.trim().lowercase() in realNames }, now, request.date,
            initialTemplate = request.template,
            onDismiss = { plan = null }, onSaved = { model.planSaved(it) })
    }
    if (editTimes) ShiftTimesDialog(onAdd = { editTimes = false; openPlan() }) { editTimes = false }
    pending?.let { (action, original) ->
        val item = original?.let { source -> board?.items?.find { it.id == source.id } ?: board?.current?.takeIf { it.id == source.id } ?: source }
        ShiftActionDialog(action, item, state, onDismiss = { if (!state.busy) pending = null }) { reason, breakType ->
            when (action) {
                "clock-in" -> model.clockIn(item?.id) { pending = null }
                "break" -> item?.let { model.startBreak(it, breakType) { pending = null } }
                else -> item?.let { model.action(it, action, reason) { pending = null } }
            }
        }
    }
}

// ---------- The calendar's own bar ----------

/** Search on the left; the month (with Today when another month is shown), Filters, shift times and refresh on the right. */
@Composable
private fun CalendarBar(
    size: ScreenSize, label: String, anchor: LocalDate, showToday: Boolean,
    onPrevious: () -> Unit, onNext: () -> Unit, onToday: () -> Unit, onPick: (LocalDate) -> Unit,
    query: String, onQuery: (String) -> Unit, loading: Boolean, onRefresh: () -> Unit, filters: Int, canPlanTimes: Boolean, onTimes: () -> Unit,
    options: @Composable ColumnScope.(close: () -> Unit) -> Unit, onPlan: (() -> Unit)? = null,
    // POS → My shift → Team: only these months can be shown; the date button lists them instead of a date picker.
    months: List<LocalDate>? = null,
    // Admin Hub → Shifts: Week | By person | Month.
    view: ShiftView = ShiftView.MONTH, onView: ((ShiftView) -> Unit)? = null,
    // The page's own buttons (Plan shifts…), at the end of the bar; true = icons only where words don't fit.
    actions: (@Composable (Boolean) -> Unit)? = null,
    // The arrows move one day (Admin Hub → Shifts), not a week or a month.
    byDay: Boolean = false,
    // Search, filters and shift times; the year has none (it only sends you to a month).
    tools: Boolean = true
) {
    val weekView = view != ShiftView.MONTH
    val viewSwitch: @Composable (Modifier) -> Unit = { m ->
        val nameOf: (ShiftView) -> String = { if (size.isPhone) it.short else it.label }
        if (onView != null) OverviewTabs(ShiftView.entries.map(nameOf), nameOf(view), { picked -> onView(ShiftView.entries.first { nameOf(it) == picked }) }, m,
            height = PhoneControlHeight)
    }
    val first = months == null || LocalDate(anchor.year, anchor.month, 1) > months.first()
    val last = months == null || LocalDate(anchor.year, anchor.month, 1) < months.last()
    val month: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // No Today button: the date picker has Today (user, 2026-10-31).
            BarSquare(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, when { byDay -> "Previous day"; weekView -> "Previous week"; else -> "Previous month" }, onPrevious, enabled = first)
            DateButton(label, anchor, when { size.isPhone -> Modifier.weight(1f); size.isDesktop -> Modifier.width(186.dp); else -> Modifier.width(178.dp) }, onPick, months)
            BarSquare(Icons.AutoMirrored.Outlined.KeyboardArrowRight, when { byDay -> "Next day"; weekView -> "Next week"; else -> "Next month" }, onNext, enabled = last)
        }
    }
    val search: @Composable (Modifier) -> Unit = { m -> if (tools) SearchField(query, onQuery, m, placeholder = "Search staff", height = PhoneControlHeight) else Spacer(m) }
    val filterButton: @Composable () -> Unit = { if (tools) PhoneOptionsButton(Icons.Outlined.FilterList, "Filters", filters, options) }
    val refresh: @Composable () -> Unit = { RefreshButton(loading, onRefresh, size = PhoneControlHeight) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = if (size.isPhone) 10.dp else 14.dp, vertical = 12.dp)) {
        // One row when everything fits (words on every button from 1410 dp, the less used ones as icons from 1190 dp);
        // narrower, the same bar takes two rows.
        val room = maxWidth
        val oneRow = !size.isPhone && room >= 1190.dp
        val wordsFit = room >= 1410.dp
        val divider: @Composable () -> Unit = { Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Kit.Border)) }
        when {
            size.isPhone -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    search(Modifier.weight(1f)); filterButton()
                    onPlan?.let { PlanButton(it) }
                    actions?.invoke(true)
                }
                if (onView != null) viewSwitch(Modifier.fillMaxWidth())
                month(Modifier.fillMaxWidth())
            }
            oneRow -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The search takes the room on the left (up to 320 dp); everything else stays against the right edge.
                Box(Modifier.weight(1f)) { search(Modifier.widthIn(max = 320.dp).fillMaxWidth()) }
                Spacer(Modifier.width(4.dp))
                viewSwitch(Modifier.width(ViewSwitchWidth))
                month(Modifier)
                Spacer(Modifier.width(2.dp))
                filterButton()
                if (canPlanTimes && tools) BarSquare(Icons.Outlined.Tune, "Edit shift times", onTimes)
                refresh()
                if (actions != null) { divider(); actions(!wordsFit) }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { search(Modifier.widthIn(max = 320.dp).fillMaxWidth()) }
                    actions?.invoke(room < 800.dp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    viewSwitch(Modifier.width(ViewSwitchWidth))
                    month(Modifier)
                    Spacer(Modifier.weight(1f))
                    filterButton()
                    if (canPlanTimes && tools && size.isDesktop) BarSquare(Icons.Outlined.Tune, "Edit shift times", onTimes)
                    refresh()
                }
            }
        }
    }
}

@Composable
private fun BarSquare(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.size(PhoneControlHeight), shape = RoundedCornerShape(8.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, description, Modifier.size(19.dp), tint = if (enabled) Kit.Ink else Kit.Faint) }
    }
}

/** "Plan" on a phone's calendar bar: the edge button's job where there's no room for it. */
@Composable
private fun PlanButton(onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.height(PhoneControlHeight), shape = RoundedCornerShape(8.dp), color = Kit.Green) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Outlined.Add, null, Modifier.size(17.dp), tint = Color.White)
            Text("Plan", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color.White, maxLines = 1)
        }
    }
}

@Composable
private fun DateButton(label: String, anchor: LocalDate, modifier: Modifier, onPick: (LocalDate) -> Unit, months: List<LocalDate>? = null) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(onClick = { open = true }, modifier = Modifier.fillMaxWidth().height(PhoneControlHeight), shape = RoundedCornerShape(8.dp), color = Color.White,
            border = BorderStroke(1.dp, if (open) Kit.Green else Kit.Border)) {
            Row(Modifier.padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Outlined.CalendarToday, null, Modifier.size(16.dp), tint = Kit.Green)
                Text(label, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink, maxLines = 1, textAlign = TextAlign.Center)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = Kit.Muted)
            }
        }
        DropdownMenu(open, { open = false }, offset = DpOffset(0.dp, 6.dp), shape = RoundedCornerShape(12.dp), containerColor = Color.White, shadowElevation = 8.dp) {
            if (months == null) CompactDatePicker(anchor) { onPick(it); open = false }
            else months.forEach { month ->
                val chosen = month.month == anchor.month && month.year == anchor.year
                Text(monthLabel(month), Modifier.widthIn(min = 186.dp).clickable { onPick(month); open = false }.padding(horizontal = 16.dp, vertical = 10.dp), fontFamily = Inter(),
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.sp, color = if (chosen) Kit.Green else Kit.Ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StatePage(modifier: Modifier, title: String, hint: String, icon: ImageVector, action: (@Composable () -> Unit)? = null) {
    Surface(modifier.fillMaxWidth().heightIn(min = 360.dp), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 360.dp), contentAlignment = Alignment.Center) { OverviewEmpty(title, hint, icon, action = action) }
    }
}

// ---------- My shift → Team (read-only) ----------

private fun monthLabel(month: LocalDate) = "${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}"

/**
 * Who works (user, 2026-10-31: "same as in the Admin Hub, one month before and one month ahead"): the Admin Hub's month
 * calendar for everyone they may see, read-only, from last month to next month. A day opens the day window as one list of
 * who works (no role bar, user 2026-10-31) or a timeline, with nothing to change there; a person opens their shift.
 */
@Composable
internal fun TeamMonth(state: ShiftState, model: ShiftScreenModel, size: ScreenSize, now: Instant, modifier: Modifier, openDay: LocalDate? = null, onOpen: (ShiftItem) -> Unit) {
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<String?>(null) }
    var show by remember { mutableStateOf(ShiftShow.ALL) }
    var dayOpen by remember { mutableStateOf(openDay) }
    val glide = remember { TodayGlide() }
    val zone = state.zone
    val today = now.toLocalDateTime(zone).date
    val thisMonth = LocalDate(today.year, today.month, 1)
    val months = listOf(thisMonth.minus(DatePeriod(months = 1)), thisMonth, thisMonth.plus(DatePeriod(months = 1)))
    val anchor = state.teamMonth ?: thisMonth
    val monthDays = (0..41).map { anchor.weekStart().plus(DatePeriod(days = it)) }.let { days ->
        days.take((days.indexOfLast { it.month == anchor.month } / 7 + 1) * 7)
    }
    val periodDays = monthDays.filter { it.month == anchor.month }
    val board = state.team
    // MOCK (step 7): the made-up team shows here too.
    val mockOn = ShiftMock.on && board != null
    val rawItems = board?.items.orEmpty() + if (mockOn) ShiftMock.adminItems(state.zone) else emptyList()
    // The server decides who shows here (Admin Hub → Settings → Shifts).
    val knownStaff = (board?.staff.orEmpty() + (if (mockOn) ShiftMock.staff else emptyList()) + rawItems.map { ShiftStaff(it.userId, it.userName) })
        .distinctBy { it.id }
    val all = rawItems
    val groups = knownStaff.groupBy { staffGroupOf(it.roles) }.toList().sortedWith(compareBy({ it.first.order }, { it.first.label }))
    val peopleIds = knownStaff.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .filter { group == null || staffGroupOf(it.roles).key == group }.mapTo(HashSet()) { it.id }
    val shown = all.filter { it.userId in peopleIds && show.matches(lookOf(it, now)) }
    val options: @Composable ColumnScope.(() -> Unit) -> Unit = { close ->
        OptionGroup("Team")
        OptionLine("Everyone", group == null, { group = null; close() }, icon = Icons.Outlined.Groups, count = knownStaff.size)
        groups.forEach { (g, members) -> OptionLine(g.label, group == g.key, { group = g.key; close() }, icon = groupIcon(g), color = groupColor(g), count = members.size) }
        OptionGroup("Show")
        ShiftShow.entries.forEach { option ->
            OptionLine(option.label, show == option, { show = option; close() }, icon = option.icon, color = option.color,
                count = all.count { it.start.localDate(zone) in periodDays && option.matches(lookOf(it, now)) })
        }
    }
    val calendar: @Composable () -> Unit = {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
            Column {
                CalendarBar(
                    size, label = monthLabel(anchor), anchor = anchor, showToday = false,
                    onPrevious = { model.teamMonth(anchor.minus(DatePeriod(months = 1))) }, onNext = { model.teamMonth(anchor.plus(DatePeriod(months = 1))) },
                    onToday = { model.teamMonth(today) }, onPick = { model.teamMonth(it) },
                    query = query, onQuery = { query = it }, loading = state.loading || state.teamLoading, onRefresh = { model.clearError(); model.refresh() },
                    filters = (if (group != null) 1 else 0) + (if (show != ShiftShow.ALL) 1 else 0), canPlanTimes = false, onTimes = {}, options = options, months = months
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Border))
                if (board == null) TeamMonthShapes(monthDays.size / 7, size.isPhone)
                else MonthGrid(size.isPhone, anchor, monthDays, shown, zone, today, now, canAdd = false, glide, onDay = { dayOpen = it },
                    teams = knownStaff.associate { it.id to staffGroupOf(it.roles) })
            }
        }
    }
    // The desktop's page doesn't scroll, so the calendar scrolls here; on phones and tablets the page does.
    if (size.isDesktop) Box(modifier.onGloballyPositioned { if (!glide.done) glide.view = it.positionInRoot().y to it.size.height }) {
        val scroll = rememberScrollState()
        GlideToToday(glide, scroll)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 12.dp)) { calendar() }
        EdgeScrollbar(scroll)
    } else Box(modifier) { calendar() }

    dayOpen?.takeIf { board != null }?.let { day ->
        // Nothing can be changed here, also for someone who can plan (that's in the Admin Hub).
        ShiftDayDialog(
            day, periodDays.first(), periodDays.last(), today, now, zone, state.copy(permissions = state.permissions - "SHIFT_MANAGE"), people = knownStaff, items = all,
            message = null, onDay = { dayOpen = it }, onDismiss = { dayOpen = null }, onOpen = onOpen, onEdit = {}, onRemove = {}, onAttendance = {},
            onQuickAdd = { _, _ -> }, onAddAt = { _, _, _ -> }, onPlan = {}, listOnly = true
        )
    }
}

/** While a month loads: its week rows as pulsing shapes. */
@Composable
private fun TeamMonthShapes(weeks: Int, phone: Boolean) {
    val alpha = com.saporini.mobile_desktop.core.components.rememberSkeletonAlpha("team-month")
    Column(Modifier.fillMaxWidth().padding(12.dp).graphicsLayer { this.alpha = alpha }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(weeks.coerceAtLeast(5)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(if (phone) 3 else 7) { com.saporini.mobile_desktop.core.components.SkeletonBox(Modifier.weight(1f).height(126.dp), shape = RoundedCornerShape(10.dp)) }
            }
        }
    }
}

/** What the computer's calendar card shows: the view and the first day of its week, month or year (the slide's key). */
private data class ShownPeriod(val view: ShiftView, val start: LocalDate)

/** The seven days from [monday]. */
private fun weekOf(monday: LocalDate) = (0..6).map { monday.plus(DatePeriod(days = it)) }

/** The shifts one calendar grid draws: the filtered records and everything (for who's busy when). */
private class SlotShifts(val records: List<ShiftItem>, val all: List<ShiftItem>)

/**
 * The left column's own scrollbar (user, 2026-12-09: "it should be very small"): a 3 dp line, no track, a little darker and
 * wider under the mouse; it can be dragged. Nothing when there's nothing to scroll.
 */
@Composable
private fun SlimBar(state: ScrollState, modifier: Modifier) {
    val max = state.maxValue
    if (max <= 0 || max == Int.MAX_VALUE) return
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.width(8.dp).fillMaxHeight().hoverable(hover)) {
        val track = constraints.maxHeight.toFloat()
        if (track <= 0f || constraints.maxHeight == androidx.compose.ui.unit.Constraints.Infinity) return@BoxWithConstraints
        val thumb = (track * track / (track + max)).coerceAtLeast(with(density) { 28.dp.toPx() }).coerceAtMost(track)
        val room = (track - thumb).coerceAtLeast(1f)
        val drag = androidx.compose.foundation.gestures.rememberDraggableState { delta -> state.dispatchRawDelta(delta * max / room) }
        Box(
            Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, (room * state.value / max).toInt()) }
                .width(if (hovered) 4.dp else 3.dp).height(with(density) { thumb.toDp() })
                .clip(RoundedCornerShape(50)).background(Kit.Ink.copy(alpha = if (hovered) 0.32f else 0.16f))
                .draggable(drag, androidx.compose.foundation.gestures.Orientation.Vertical)
        )
    }
}
