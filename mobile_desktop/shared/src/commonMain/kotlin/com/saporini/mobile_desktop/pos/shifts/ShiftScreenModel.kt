package com.saporini.mobile_desktop.pos.shifts

import cafe.adriel.voyager.core.model.ScreenModel
import com.saporini.mobile_desktop.core.network.ApiException
import com.saporini.mobile_desktop.core.session.SessionManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.*
import kotlin.time.Clock

internal data class ShiftState(
    val date: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    val monthView: Boolean = false, val boardFrom: LocalDate? = null, val boardTo: LocalDate? = null,
    // Admin Hub → Shifts → Year: the whole year (user, 2026-12-07: "make it by the year also").
    val yearView: Boolean = false,
    val board: ShiftBoard? = null, val loading: Boolean = true, val busy: Boolean = false,
    // My shift (POS): my pay for the week shown; null until loaded or when it couldn't be read.
    val pay: PayReport? = null,
    val error: String? = null, val notice: String? = null, val userId: String? = null,
    val permissions: Set<String> = emptySet(), val ready: Boolean = false,
    // The signed-in person's roles: they see shifts of people at their level or below (ShiftVisibility).
    val viewerRoles: List<String> = emptyList(),
    // Adding several shifts at once: how far it got.
    val planning: PlanProgress? = null,
    // My shift → Team: who works in the month shown (last month to next month).
    val team: ShiftBoard? = null, val teamMonth: LocalDate? = null, val teamLoading: Boolean = false
) {
    val viewerRank get() = ShiftVisibility.rankOf(viewerRoles)
    val zone get() = board?.timezone?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    val canManage get() = "SHIFT_MANAGE" in permissions
    // Salary is its own permission since 2026-11-19 (user: not for admins by default).
    val canManagePay get() = "SALARY_MANAGE" in permissions
    val canSelf get() = "SHIFT_SELF" in permissions
    // My shift's pay and the team's shifts are their own permissions (user, 2026-11-20).
    val canSeePay get() = "SHIFT_PAY_SELF" in permissions
    val canSeeTeam get() = "SHIFT_TEAM" in permissions
    val canRead get() = "SHIFT_READ" in permissions || canManage
    val weekStart get() = date.minus(DatePeriod(days = date.dayOfWeek.ordinal))
}
internal data class PlanProgress(val done: Int, val total: Int)
/** How adding several shifts went: how many were added, and why the others weren't. */
internal data class PlanOutcome(val added: Int, val problems: List<Pair<PlannedShift, String>>)

internal class ShiftScreenModel(private val repository: ShiftRepository, private val session: SessionManager) : ScreenModel {
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(ShiftState())
    val state = mutable.asStateFlow()
    private var admin = false
    private var restaurant: String? = null
    private var branch: String? = null
    private var generation = 0
    private var refreshJob: Job? = null
    private var observer: Job? = null
    fun start(management: Boolean) {
        if (observer != null) return
        admin = management
        observer = work.launch {
            session.currentUser.collectLatest { user ->
                generation++; refreshJob?.cancel()
                restaurant = user?.restaurantId; branch = user?.defaultBranchId
                mutable.value = ShiftState(userId = user?.id, permissions = user?.permissions.orEmpty().toSet(), ready = restaurant != null && branch != null,
                    viewerRoles = user?.roles.orEmpty())
                refresh()
            }
        }
    }
    fun date(date: LocalDate, monthView: Boolean = mutable.value.monthView, yearView: Boolean = mutable.value.yearView) {
        if (mutable.value.busy) return
        val old = mutable.value
        val (nextFrom, nextTo) = rangeOf(date, monthView, yearView)
        mutable.update { it.copy(date = date, monthView = monthView, yearView = yearView) }
        if (old.boardFrom != nextFrom || old.boardTo != nextTo || old.board == null) {
            generation++
            // Pay belongs to the selected date range too. Clear it before loading a new range so an API failure
            // cannot leave the previous week's wages and tips visible under the newly selected dates.
            // Loading from this moment: the screen keeps showing the last range meanwhile, never "Couldn't load" for a frame
            // (which also cut the year → month zoom short).
            mutable.update { it.copy(board = null, boardFrom = null, boardTo = null, pay = null, loading = true) }
            refresh()
        }
    }
    // My shift also loads the following week, so the next shift shows even when it isn't this week.
    private fun weekSpan() = if (admin) 6 else 13
    /** The days loaded for [date]: its year, its month, or its week. */
    private fun rangeOf(date: LocalDate, monthView: Boolean, yearView: Boolean): Pair<LocalDate, LocalDate> = when {
        yearView -> LocalDate(date.year, 1, 1) to LocalDate(date.year, 12, 31)
        monthView -> LocalDate(date.year, date.month, 1).let { it to it.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)) }
        else -> date.minus(DatePeriod(days = date.dayOfWeek.ordinal)).let { it to it.plus(DatePeriod(days = weekSpan())) }
    }
        fun clearError() { mutable.update { it.copy(error = null, notice = null) } }
    fun refresh() {
        if (mutable.value.busy) return
        refreshJob?.cancel()
        refreshJob = work.launch { load(generation) }
    }
    private suspend fun load(token: Int) {
        val r = restaurant; val b = branch
        if (r == null || b == null) { mutable.update { it.copy(loading = false, error = "Choose a restaurant and branch to view shifts.") }; return }
        val s = mutable.value
        if ((admin && !s.canRead) || (!admin && !s.canSelf)) { mutable.update { it.copy(loading = false, error = "You do not have access to this shift view. Sign in again if your permissions recently changed.") }; return }
        mutable.update { it.copy(loading = true) }
        try {
            val (from, to) = rangeOf(s.date, s.monthView, s.yearView)
            // The server gives at most a month at a time, so a year comes as its twelve months at once, put together.
            val board = if (s.yearView) coroutineScope {
                (1..12).map { m ->
                    val first = LocalDate(from.year, m, 1)
                    async { repository.board(r, b, first.toString(), first.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).toString(), !admin) }
                }.awaitAll()
            }.let { months -> months.first().copy(items = months.flatMap { it.items }.distinctBy { it.id }, staff = months.flatMap { it.staff }.distinctBy { it.id }) }
            else repository.board(r, b, from.toString(), to.toString(), !admin)
            // The usual shifts come from the server too; the shifts still show when they can't be read.
            ShiftTemplates.connect(repository, r, b)
            runCatching { repository.templates(r, b) }.onFailure { if (it is CancellationException) throw it }.getOrNull()?.let(ShiftTemplates::fill)
            // My pay for the week on screen. Pay is extra: the shifts still show when it can't be read.
            val pay = if (admin || !mutable.value.canSeePay) null else runCatching { repository.pay(r, b, from.toString(), from.plus(DatePeriod(days = 6)).toString(), mine = true) }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (token == generation) mutable.update { it.copy(board = board, boardFrom = from, boardTo = to, loading = false, error = null, pay = pay) }
            if (!admin && teamActive && token == generation) teamMonth(mutable.value.teamMonth ?: today())
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (token == generation) mutable.update { it.copy(loading = false, error = friendly(e)) } }
    }

    // My shift → Team: who works, one month at a time. The server shares it with everyone who has shifts of their own, from
    // last month to next month and only people at their level or below.
    private var teamActive = false
    private var teamJob: Job? = null
    private fun today() = Clock.System.now().toLocalDateTime(mutable.value.zone).date
    fun showTeam(active: Boolean) {
        if (teamActive == active) return
        teamActive = active
        if (active) teamMonth(mutable.value.teamMonth ?: today())
    }
    /** Shows [date]'s month, kept between last month and next month. */
    fun teamMonth(date: LocalDate) {
        val r = restaurant ?: return; val b = branch ?: return
        val thisMonth = today().let { LocalDate(it.year, it.month, 1) }
        val month = LocalDate(date.year, date.month, 1).coerceIn(thisMonth.minus(DatePeriod(months = 1)), thisMonth.plus(DatePeriod(months = 1)))
        // Another month starts from its loading shapes; the same month refreshes quietly.
        mutable.update { it.copy(teamMonth = month, team = it.team.takeIf { _ -> it.teamMonth == month }, teamLoading = true) }
        teamJob?.cancel()
        val token = generation
        teamJob = work.launch {
            try {
                val team = repository.board(r, b, month.toString(), month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).toString(), mine = false)
                if (token == generation) mutable.update { it.copy(team = team, teamLoading = false) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (token == generation) mutable.update { it.copy(teamLoading = false, error = friendly(e)) } }
        }
    }

    /**
     * Adds [shifts] one by one (the server saves one shift per request), counting as it goes. A shift the server
     * refuses (say the person already works then) is reported in the outcome; the others are still added.
     */
    fun planMany(shifts: List<PlannedShift>, done: (PlanOutcome) -> Unit) {
        if (mutable.value.busy || shifts.isEmpty()) return
        refreshJob?.cancel()
        val r = restaurant ?: return; val b = branch ?: return; val token = generation
        mutable.update { it.copy(busy = true, error = null, notice = null, planning = PlanProgress(0, shifts.size)) }
        work.launch {
            val problems = mutableListOf<Pair<PlannedShift, String>>()
            var added = 0
            shifts.forEachIndexed { index, shift ->
                try {
                    repository.schedule(r, b, null, ShiftSchedule(shift.userId, shift.start.toString(), shift.end.toString(), shift.notes))
                    added++
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { problems += shift to friendly(e) }
                if (token == generation) mutable.update { it.copy(planning = PlanProgress(index + 1, shifts.size)) }
            }
            if (token != generation) return@launch
            mutable.update {
                it.copy(busy = false, planning = null,
                    notice = when { problems.isNotEmpty() -> null; added == 1 -> "Shift added."; else -> "$added shifts added." })
            }
            done(PlanOutcome(added, problems))
            load(token)
        }
    }
    /** A notice from a dialog that saved something itself. */
    fun say(message: String) { mutable.update { it.copy(notice = message) } }
    /** A plan was saved: say so, and show the shifts it made. */
    fun planSaved(message: String) { say(message); refresh() }
    private fun mutate(message: String, onSuccess: () -> Unit, action: suspend (String, String) -> Unit) {
        if (mutable.value.busy) return
        refreshJob?.cancel()
        val r = restaurant ?: return; val b = branch ?: return; val token = generation
        mutable.update { it.copy(busy = true, error = null, notice = null) }
        work.launch {
            try {
                action(r, b)
                if (token == generation) { mutable.update { it.copy(notice = message) }; onSuccess(); load(token) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (token == generation) {
                    if (e is ApiException && e.status == 409) load(token)
                    mutable.update { it.copy(error = friendly(e)) }
                }
            } finally { if (token == generation) mutable.update { it.copy(busy = false) } }
        }
    }
    fun clockIn(id: String?, done: () -> Unit) = mutate("You are clocked in.", done) { r, b -> repository.clockIn(r, b, id) }
    fun action(item: ShiftItem, action: String, reason: String?, done: () -> Unit) = mutate("Shift updated.", done) { r, b -> repository.action(r, b, item.id, action, ShiftAction(item.version, reason)) }
    fun startBreak(item: ShiftItem, type: String, done: () -> Unit) = mutate("Your break has started.", done) { r, b -> repository.startBreak(r, b, item.id, ShiftBreakRequest(item.version, type)) }
    fun schedule(id: String?, request: ShiftSchedule, done: () -> Unit) = mutate("Shift saved.", done) { r, b -> repository.schedule(r, b, id, request) }
    /** Change this shift: each shift in [items] saved with its new hours ([hours] gives them). */
    fun retime(items: List<ShiftItem>, hours: (ShiftItem) -> ShiftSchedule, done: () -> Unit) =
        mutate(if (items.size == 1) "Shift saved." else "${items.size} shifts saved.", done) { r, b -> items.forEach { repository.schedule(r, b, it.id, hours(it)) } }
    fun correct(item: ShiftItem, request: ShiftCorrection, done: () -> Unit) = mutate("Attendance corrected. The change has been recorded.", done) { r, b -> repository.correct(r, b, item.id, request) }
    override fun onDispose() { work.cancel() }
    private fun friendly(e: Exception) = if (e is ApiException) e.message else "Couldn't connect to shifts. Check your connection and try again."
}
