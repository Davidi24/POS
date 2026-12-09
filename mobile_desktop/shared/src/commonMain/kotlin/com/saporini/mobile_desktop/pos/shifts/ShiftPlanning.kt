package com.saporini.mobile_desktop.pos.shifts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

// Planning shifts: the restaurant's usual shift times, who may see whose shifts, and turning "these people, this
// shift, these days" into the single shifts the server saves.

/**
 * A usual shift ("Morning 09:00–17:00"), for the roles in [roles] (none = everyone; user, 2026-10-31), with the [icon]
 * picked for it (none = the part of the day it starts in). A shift that ends at or before it starts ends the next day.
 * At the branch worked in it runs on [weekdays] (0 = Monday) from [startsOn] for [lengthCount] of [lengthUnit] (no unit =
 * forever; without weekdays it isn't on any day yet), for [people] (by id, with the turn each starts on), taking turns with
 * [turnShifts] [turnBy] day or by week (user, 2026-12-09: "day: one day I work this shift, the next day the other; week: one
 * week this shift, the next week the other"). [turnEvery] stays 1 (weeks; the planner no longer offers more).
 */
internal data class ShiftTemplate(
    val id: String, val name: String, val start: LocalTime, val end: LocalTime, val roles: List<TemplateRoleDto> = emptyList(), val icon: String? = null,
    val weekdays: Set<Int> = emptySet(), val startsOn: LocalDate? = null, val lengthUnit: LengthUnit? = null, val lengthCount: Int = 1,
    val people: Map<String, Int> = emptyMap(), val turnEvery: Int = 1, val turnShifts: List<String> = emptyList(),
    val turnBy: TurnBy = TurnBy.WEEK
) {
    /** Whether it's on the calendar that day. */
    fun runsOn(day: LocalDate): Boolean {
        val from = startsOn ?: return false
        if (day < from || day.dayOfWeek.ordinal !in weekdays) return false
        return lengthUnit == null || day <= lengthUnit.lastDay(from, lengthCount)
    }
    val overnight get() = end <= start
    val minutes: Long get() = ((end.hour * 60 + end.minute) - (start.hour * 60 + start.minute)).let { if (it <= 0) it + 24 * 60 else it }.toLong()
    val times get() = "${start.hhmm()}–${end.hhmm()}"
    /** Who it's for, in a few words: "Waiter + Kitchen", or "Everyone". */
    val forWhom: String get() = if (roles.isEmpty()) "Everyone" else roles.joinToString(" + ") { it.name }
    /** Someone can be put on it when it's for everyone or for one of their roles. */
    fun fits(person: ShiftStaff): Boolean = roles.isEmpty() || person.roles.any { role -> roles.any { it.name.equals(role, ignoreCase = true) } }
}

/**
 * The restaurant's usual shifts, kept on the server (`/restaurants/{r}/shift-templates`, since 2026-10-31): the app's copy,
 * filled when Shifts loads ([fill]) and changed through [save] / [delete]. Until it's connected (look checks) the five
 * starting shifts are used and changes stay in the app.
 */
/** The shifts on the calendar that day: those that run then, and those another one takes turns with. */
internal fun List<ShiftTemplate>.runningOn(day: LocalDate): List<ShiftTemplate> =
    filter { shift -> shift.runsOn(day) || any { other -> shift.id in other.turnShifts && other.runsOn(day) } }

/**
 * A shared shift: for everyone, or for two roles or more (user, 2026-12-09: "a shift for everyone means two or more; if it's
 * only for managers, it's inside Managers"). Plan shifts → Shift for anyone lists only these; a shift for one role shows
 * only inside that role.
 */
internal val ShiftTemplate.shared: Boolean get() = roles.size != 1

/** Whether [roleId] can be put on it: it's for everyone or names that role. */
internal fun ShiftTemplate.includes(roleId: String): Boolean = roles.isEmpty() || roles.any { it.id == roleId }

private fun sameName(a: ShiftTemplate, b: ShiftTemplate) = a.name.trim().equals(b.name.trim(), ignoreCase = true)

/**
 * [roleId]'s own version of the shared [shift]: a shift only for that role with the same name. A shared shift changed inside
 * a role becomes that role's own (user, 2026-12-09: "only if I change that shift, it updates only for waiters then").
 * MOCK link by name until the server keeps which shared shift a role's own version comes from.
 */
internal fun List<ShiftTemplate>.ownVersion(shift: ShiftTemplate, roleId: String): ShiftTemplate? =
    if (!shift.shared || !shift.includes(roleId)) null else firstOrNull { !it.shared && it.roles.single().id == roleId && sameName(it, shift) }

/** The shared shift a role's own [shift] was changed from, or null when it's only that role's. */
internal fun List<ShiftTemplate>.sharedOf(shift: ShiftTemplate): ShiftTemplate? =
    if (shift.shared) null else firstOrNull { it.shared && it.includes(shift.roles.single().id) && sameName(it, shift) }

/** The roles' own versions of the shared [shift] (each a shift only for its role). */
internal fun List<ShiftTemplate>.ownVersionsOf(shift: ShiftTemplate): List<ShiftTemplate> =
    if (!shift.shared) emptyList() else filter { !it.shared && shift.includes(it.roles.single().id) && sameName(it, shift) }

/**
 * The shifts [roleId] works: its own, and the shared ones it's on that it hasn't got its own version of (user, 2026-12-09:
 * "a shift for everyone shows inside Waiters too").
 */
internal fun List<ShiftTemplate>.forRole(roleId: String): List<ShiftTemplate> =
    filter { t -> if (t.shared) t.includes(roleId) && ownVersion(t, roleId) == null else t.roles.single().id == roleId }

/**
 * When a plan has people working: its hours, the days of the week and its dates (no end = forever). An overnight shift runs
 * into the next day.
 */
internal class PlanWhen(val start: LocalTime, val end: LocalTime, val weekdays: Set<Int>, val from: LocalDate, val until: LocalDate?) {
    fun runs(day: LocalDate) = day >= from && (until == null || day <= until) && day.dayOfWeek.ordinal in weekdays
    /** Its hours in minutes from the start of its day (past 24:00 when it ends the next day). */
    fun span(): Pair<Int, Int> {
        val s = start.hour * 60 + start.minute
        val e = end.hour * 60 + end.minute
        return s to if (e <= s) e + 24 * 60 else e
    }
    /**
     * Whether someone on both would be working two shifts at the same time: a day both run on with hours that overlap, or an
     * overnight one running into the other's next day. One ending as the other starts is fine.
     */
    fun overlaps(other: PlanWhen): Boolean {
        val (s1, e1) = span()
        val (s2, e2) = other.span()
        // The first days they both run cover every weekday; a day either side for overnight shifts.
        val first = maxOf(from, other.from).plus(DatePeriod(days = -1))
        val sooner = listOfNotNull(until, other.until).minOrNull()?.plus(DatePeriod(days = 1))
        val last = first.plus(DatePeriod(days = 8)).let { if (sooner != null && sooner < it) sooner else it }
        var day = first
        while (day <= last) {
            if (runs(day)) for (offset in -1..1) {
                val shift = offset * 24 * 60
                if (other.runs(day.plus(DatePeriod(days = offset))) && s1 < e2 + shift && s2 + shift < e1) return true
            }
            day = day.plus(DatePeriod(days = 1))
        }
        return false
    }
}

/** When a usual shift has people working, as it's saved (null when it has no days). */
internal val ShiftTemplate.planWhen: PlanWhen?
    get() = startsOn?.takeIf { weekdays.isNotEmpty() }?.let { PlanWhen(start, end, weekdays, it, lengthUnit?.lastDay(it, lengthCount)) }

/**
 * The other usual shifts some of [people] already work at the same time as [plan], each with who (user, 2026-12-09: "people
 * can't work two shifts at the same time"). The shift itself ([self]) and the shifts it takes turns with are left out: those
 * are worked one week each.
 */
internal fun List<ShiftTemplate>.peopleClashes(self: String?, plan: PlanWhen, people: Set<String>, turns: List<String> = emptyList()): List<Pair<ShiftTemplate, Set<String>>> =
    mapNotNull { other ->
        if (other.id == self || other.id in turns || (self != null && self in other.turnShifts)) return@mapNotNull null
        val both = people intersect other.people.keys
        val theirs = other.planWhen
        if (both.isEmpty() || theirs == null || !plan.overlaps(theirs)) null else other to both
    }

/** What saving a plan did: a problem to show, or how many shifts were made and how many were left out (already working). */
internal data class PlanAnswer(val problem: String? = null, val added: Int = 0, val skipped: Int = 0)

/** How long a shift runs when it isn't forever: a number of days, weeks or months from its start. */
internal enum class LengthUnit(val label: String, val most: Int) {
    DAYS("Days", 31), WEEKS("Weeks", 52), MONTHS("Months", 12);

    fun lastDay(start: LocalDate, count: Int): LocalDate = when (this) {
        DAYS -> start.plus(DatePeriod(days = count - 1))
        WEEKS -> start.plus(DatePeriod(days = count * 7 - 1))
        MONTHS -> start.plus(DatePeriod(months = count)).plus(DatePeriod(days = -1))
    }
}

/**
 * A new shift left half made in Plan shifts (user, 2026-12-09: "if someone starts creating a shift and leaves it in the
 * middle, make it a draft, so I can come back to it"): everything typed so far, the step it was on and the furthest one
 * reached.
 */
internal data class ShiftDraft(
    val id: String, val name: String, val start: LocalTime?, val end: LocalTime?, val icon: String?, val roleIds: Set<String>,
    val weekdays: Set<Int>, val startsOn: LocalDate, val forever: Boolean, val unit: LengthUnit, val length: Int,
    val people: Map<String, Int>, val turnsOn: Boolean, val turnShifts: List<String>, val turnBy: TurnBy,
    val step: PlanStep, val reached: PlanStep
)

/** How people take turns between shifts: a different shift each day they work, or each week. */
internal enum class TurnBy { DAY, WEEK }

/** Whether [id] is a new shift's (a draft), not a saved one's. */
internal fun isDraftId(id: String?) = id != null && (id == DraftId || id.startsWith("$DraftId:"))

internal fun newDraftId() = "$DraftId:${kotlin.random.Random.nextLong().toULong().toString(36)}"

/**
 * The drafts of the restaurant and branch worked in, newest first. MOCK: kept in the app while it runs; the production pass
 * keeps them on the server (who started it, when, everything typed), so they show on every device.
 */
internal object ShiftDrafts {
    private val kept = MutableStateFlow<List<ShiftDraft>>(emptyList())
    private val byPlace = mutableMapOf<String, List<ShiftDraft>>()
    private var place = ""
    val all: StateFlow<List<ShiftDraft>> = kept.asStateFlow()
    private fun change(edit: (List<ShiftDraft>) -> List<ShiftDraft>) = kept.update(edit)
    /** Each restaurant and branch keeps its own. */
    fun usePlace(key: String) {
        if (key == place) return
        byPlace[place] = kept.value
        place = key
        change { byPlace[key].orEmpty() }
    }
    fun find(id: String?): ShiftDraft? = kept.value.firstOrNull { it.id == id }
    /** Keeps [draft], first in the list. */
    fun put(draft: ShiftDraft) = change { list -> listOf(draft) + list.filter { it.id != draft.id } }
    fun update(id: String, edit: (ShiftDraft) -> ShiftDraft) = change { list -> list.map { if (it.id == id) edit(it) else it } }
    fun remove(id: String) = change { list -> list.filter { it.id != id } }
}

internal object ShiftTemplates {
    // None to start with: a restaurant makes its own (user, 2026-10-31: "no default shifts, I choose them from the beginning").
    private val saved = MutableStateFlow<List<ShiftTemplate>>(emptyList())
    // MOCK: shifts whose people swap by day, by id (the server only knows weeks yet).
    private val turnBys = mutableMapOf<String, TurnBy>()
    // Only shifts with their days show anywhere (user, 2026-12-09: "I can't create a shift without days or the people who work
    // it, so it shouldn't show"); one saved before that rule without days stays out of sight.
    private val shown = MutableStateFlow<List<ShiftTemplate>>(emptyList())
    val all: StateFlow<List<ShiftTemplate>> = shown.asStateFlow()
    private fun change(edit: (List<ShiftTemplate>) -> List<ShiftTemplate>) {
        saved.update(edit)
        shown.value = saved.value.filter { it.weekdays.isNotEmpty() }
    }
    private val choices = MutableStateFlow<List<TemplateRoleDto>>(emptyList())
    /** The roles a shift can be for: the restaurant's paid roles. */
    val roles: StateFlow<List<TemplateRoleDto>> = choices.asStateFlow()
    private var repository: ShiftRepository? = null
    private var restaurant: String? = null
    private var branch: String? = null

    fun connect(repository: ShiftRepository, restaurant: String, branch: String? = null) {
        this.repository = repository
        this.restaurant = restaurant
        this.branch = branch
        ShiftDrafts.usePlace("$restaurant|${branch.orEmpty()}")
    }

    fun fill(dto: ShiftTemplatesDto) {
        change { dto.templates.mapNotNull { it.toTemplate() } }
        choices.value = dto.roles
    }

    /** Adds ([id] null) or changes a usual shift; answers a problem to show, or null when saved. */
    suspend fun save(id: String?, name: String, start: LocalTime, end: LocalTime, roleIds: List<String>, icon: String? = null): String? =
        saveShift(id, name, start, end, roleIds, icon).first

    /** Adds ([id] null) or changes a usual shift; answers a problem to show (null when saved) and the saved shift's id. */
    suspend fun saveShift(id: String?, name: String, start: LocalTime, end: LocalTime, roleIds: List<String>, icon: String? = null): Pair<String?, String?> {
        // When it runs stays as it is.
        val plan = saved.value.firstOrNull { it.id == id }
        val repo = repository
        val r = restaurant
        if (repo == null || r == null) {
            val chosen = choices.value.filter { it.id in roleIds }
            val template = ShiftTemplate(id ?: "new-${saved.value.size}-${name.hashCode()}-${roleIds.hashCode()}", name, start, end, chosen, icon).withPlanOf(plan)
            change { list -> if (list.any { it.id == template.id }) list.map { if (it.id == template.id) template else it } else list + template }
            return null to template.id
        }
        return try {
            val savedOne = repo.saveTemplate(r, id, ShiftTemplateRequest(name, start.hhmm(), end.hhmm(), roleIds, icon)).toTemplate()?.withPlanOf(plan)
                ?: return "Couldn't read the saved shift." to null
            change { list -> if (list.any { it.id == savedOne.id }) list.map { if (it.id == savedOne.id) savedOne else it } else list + savedOne }
            null to savedOne.id
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { ((e as? com.saporini.mobile_desktop.core.network.ApiException)?.message ?: "Couldn't save the shift. Check the connection and try again.") to null }
    }

    /**
     * Makes [role]'s own version of the shared [shift] (user, 2026-12-09: "only if I change that shift inside Waiters, it
     * updates only for waiters"): a shift only for that role with the same name, at [start]–[end], running as [plan] for the
     * role's people ([rolePeople]). They come off the shared plan first, so its shifts for them go before the new ones are made.
     */
    suspend fun splitOff(shift: ShiftTemplate, role: TemplateRoleDto, rolePeople: Set<String>, start: LocalTime, end: LocalTime, icon: String?, plan: ShiftTemplate): PlanAnswer {
        val (problem, id) = saveShift(null, shift.name, start, end, listOf(role.id), icon)
        if (problem != null || id == null) return PlanAnswer(problem ?: "Couldn't read the saved shift.")
        val from = shift.startsOn
        if (shift.weekdays.isNotEmpty() && from != null && shift.people.keys.any { it in rolePeople }) {
            val off = savePlan(shift.id, shift.weekdays, from, shift.lengthUnit, shift.lengthCount, shift.people - rolePeople, shift.turnEvery, shift.turnShifts)
            if (off.problem != null) return off
        }
        val starts = plan.startsOn
        if (plan.weekdays.isEmpty() || starts == null) return PlanAnswer()
        return savePlan(id, plan.weekdays, starts, plan.lengthUnit, plan.lengthCount, plan.people.filterKeys { it in rolePeople }, plan.turnEvery,
            plan.turnShifts.filter { it != shift.id }, plan.turnBy)
    }

    /**
     * The shared [shift] for only the roles in [left] (user, 2026-12-09: "take the role off that shift to create this one"): the
     * people leaving ([leaving]) come off its plan first, so their shifts that haven't started go, then its roles change.
     */
    suspend fun takeRolesOff(shift: ShiftTemplate, left: List<TemplateRoleDto>, leaving: Set<String>): String? {
        val from = shift.startsOn
        if (shift.weekdays.isNotEmpty() && from != null && shift.people.keys.any { it in leaving }) {
            savePlan(shift.id, shift.weekdays, from, shift.lengthUnit, shift.lengthCount, shift.people - leaving, shift.turnEvery, shift.turnShifts).problem?.let { return it }
        }
        return saveShift(shift.id, shift.name, shift.start, shift.end, left.map { it.id }, shift.icon).first
    }

    /** [ids] taken off [shift]'s plan, so they can work another shift at those hours; its shifts for them that haven't started go. */
    suspend fun takePeopleOff(shift: ShiftTemplate, ids: Set<String>): String? {
        val from = shift.startsOn ?: return null
        if (shift.weekdays.isEmpty() || shift.people.keys.none { it in ids }) return null
        return savePlan(shift.id, shift.weekdays, from, shift.lengthUnit, shift.lengthCount, shift.people - ids, shift.turnEvery, shift.turnShifts).problem
    }

    /**
     * A new shift with its days and people, saved together (user, 2026-12-09: "I can't create a shift without days or people"):
     * the shift, then its plan; when the plan is refused the shift goes again, so none is left without days.
     */
    suspend fun addWithPlan(shift: ShiftTemplate, weekdays: Set<Int>, startsOn: LocalDate, unit: LengthUnit?, count: Int, people: Map<String, Int>, every: Int, turns: List<String>, by: TurnBy): PlanAnswer {
        val (problem, id) = saveShift(null, shift.name, shift.start, shift.end, shift.roles.map { it.id }, shift.icon)
        if (problem != null || id == null) return PlanAnswer(problem ?: "Couldn't read the saved shift.")
        val answer = savePlan(id, weekdays, startsOn, unit, count, people, every, turns, by)
        if (answer.problem != null) delete(id)
        return answer
    }

    /** A role's own version goes, and its people go back on the shared [shift] it came from (user, 2026-12-09: "Back to everyone's"). */
    suspend fun mergeBack(own: ShiftTemplate, shift: ShiftTemplate): PlanAnswer {
        delete(own.id)?.let { return PlanAnswer(it) }
        val from = shift.startsOn
        val back = own.people.filterKeys { it !in shift.people }
        if (shift.weekdays.isEmpty() || from == null || back.isEmpty()) return PlanAnswer()
        return savePlan(shift.id, shift.weekdays, from, shift.lengthUnit, shift.lengthCount,
            shift.people + back.mapValues { (_, turn) -> if (turn > shift.turnShifts.size) 0 else turn }, shift.turnEvery, shift.turnShifts)
    }

    /**
     * Saves how a shift runs at the branch ([unit] null = forever), who it applies to and the shifts it takes turns with, by
     * day or by week ([by] null keeps what it had); no weekdays takes it off the calendar. The server makes the shifts.
     */
    suspend fun savePlan(id: String, weekdays: Set<Int>, startsOn: LocalDate, unit: LengthUnit?, count: Int, people: Map<String, Int>, every: Int, turns: List<String>,
        by: TurnBy? = null): PlanAnswer {
        val shift = saved.value.firstOrNull { it.id == id } ?: return PlanAnswer("This shift was removed. Refresh and try again.")
        val planned = weekdays.isNotEmpty()
        // MOCK (screens round): the server only swaps by week; swapping by day is kept in the app until it has it.
        if (!planned || turns.isEmpty()) turnBys.remove(id) else if (by != null) { if (by == TurnBy.DAY) turnBys[id] = by else turnBys.remove(id) }
        val turnBy = turnBys[id] ?: TurnBy.WEEK
        // MOCK (screens round): the made-up people (ids "mock-…") aren't on the server, which can't read their ids; they stay
        // on the plan in the app only.
        val madeUp = people.filterKeys { it.startsWith("mock-") }
        val real = people - madeUp.keys
        val changed = if (planned) shift.copy(weekdays = weekdays, startsOn = startsOn, lengthUnit = unit, lengthCount = count, people = people, turnEvery = every, turnShifts = turns,
            turnBy = turnBy)
            else shift.copy(weekdays = emptySet(), startsOn = null, lengthUnit = null, lengthCount = 1, people = emptyMap(), turnEvery = 1, turnShifts = emptyList(),
                turnBy = TurnBy.WEEK)
        val repo = repository
        val r = restaurant
        val b = branch
        if (repo == null || r == null || b == null) {
            change { list -> list.map { if (it.id == id) changed else it } }
            return PlanAnswer()
        }
        return try {
            val answer = repo.savePlan(r, b, id, ShiftPlanRequest(weekdays.sorted(), startsOn.toString().takeIf { planned }, unit?.name?.takeIf { planned },
                count.takeIf { planned && unit != null }, if (planned) real.map { (who, turn) -> PlanPersonDto(who, turn) } else emptyList(), every, if (planned) turns else emptyList()))
            val savedOne = answer.template.toTemplate()?.let { if (planned) it.copy(people = it.people + madeUp) else it } ?: return PlanAnswer("Couldn't read the saved shift.")
            change { list -> list.map { if (it.id == id) savedOne else it } }
            PlanAnswer(null, answer.added, answer.skipped)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { PlanAnswer((e as? com.saporini.mobile_desktop.core.network.ApiException)?.message ?: "Couldn't save the shift. Check the connection and try again.") }
    }

    /** A copy of [shift] for [role], with the same days and length (not its people or turns). Answers a problem to show, or null. */
    suspend fun copy(shift: ShiftTemplate, role: TemplateRoleDto): String? {
        val repo = repository
        val r = restaurant
        if (repo == null || r == null) {
            change { list -> list + shift.copy(id = "copy-${list.size}-${role.id}", roles = listOf(role), people = emptyMap(), turnShifts = emptyList(), turnEvery = 1) }
            return null
        }
        val made = try {
            repo.saveTemplate(r, null, ShiftTemplateRequest(shift.name, shift.start.hhmm(), shift.end.hhmm(), listOf(role.id), shift.icon)).toTemplate() ?: return "Couldn't read the saved shift."
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { return (e as? com.saporini.mobile_desktop.core.network.ApiException)?.message ?: "Couldn't copy the shift. Check the connection and try again." }
        change { list -> list + made }
        val from = shift.startsOn
        if (shift.weekdays.isEmpty() || from == null) return null
        return savePlan(made.id, shift.weekdays, from, shift.lengthUnit, shift.lengthCount, emptyMap(), 1, emptyList()).problem
    }

    /** The same shift, keeping how [other] runs here (a plain save of the shift doesn't send it). */
    private fun ShiftTemplate.withPlanOf(other: ShiftTemplate?) = if (other == null) this else copy(weekdays = other.weekdays, startsOn = other.startsOn,
        lengthUnit = other.lengthUnit, lengthCount = other.lengthCount, people = other.people, turnEvery = other.turnEvery, turnShifts = other.turnShifts,
        turnBy = other.turnBy)

    suspend fun delete(id: String): String? {
        val repo = repository
        val r = restaurant
        if (repo != null && r != null) {
            try { repo.deleteTemplate(r, id) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { return (e as? com.saporini.mobile_desktop.core.network.ApiException)?.message ?: "Couldn't remove the shift. Check the connection and try again." }
        }
        change { list -> list.filterNot { it.id == id } }
        return null
    }

    private fun ShiftTemplateDto.toTemplate(): ShiftTemplate? {
        val from = runCatching { LocalTime.parse(start) }.getOrNull() ?: return null
        val until = runCatching { LocalTime.parse(end) }.getOrNull() ?: return null
        return ShiftTemplate(id, name, from, until, roles, icon, weekdays.toSet(), startsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            LengthUnit.entries.firstOrNull { it.name == lengthUnit }, lengthCount ?: 1, people.associate { it.userId to it.startTurn }, turnEvery ?: 1, turnShifts,
            turnBys[id]?.takeIf { turnShifts.isNotEmpty() } ?: TurnBy.WEEK)
    }
}

/** Morning, afternoon or evening, by when a shift starts. */
internal enum class DayPart(val label: String) { MORNING("Morning"), AFTERNOON("Afternoon"), EVENING("Evening") }

internal fun dayPartOf(start: LocalTime): DayPart = when {
    start.hour < 12 -> DayPart.MORNING
    start.hour < 16 -> DayPart.AFTERNOON
    else -> DayPart.EVENING
}

/**
 * Who sees whose shifts: everyone sees their own, and the shifts of people at their level or below (a waiter sees the
 * other waiters and the kitchen, not the managers; a manager sees managers and everyone under them). The server
 * enforces the same rule in the production pass; for now the screens apply it.
 */
internal object ShiftVisibility {
    // The built-in roles' ranks (as on the server). A custom role counts as a waiter's level.
    private val ranks = mapOf(
        "SUPER_ADMIN" to 60_000, "CO_SUPER_ADMIN" to 55_000, "OWNER" to 50_000, "CO_OWNER" to 40_000, "ADMIN" to 30_000,
        "MANAGER" to 20_000, "WAITER" to 10_000, "VIEWER" to 7_500, "KITCHEN" to 5_000, "CLEANER" to 4_000, "EXTRA_WORKER" to 3_000
    )
    private const val CUSTOM = 10_000

    /** "Co-Owner", "co_owner" and "CO_OWNER" are the same role. */
    fun code(role: String) = role.trim().uppercase().replace(Regex("[^A-Z0-9]+"), "_").trim('_')
    fun rankOf(role: String): Int = ranks[code(role)] ?: CUSTOM
    fun rankOf(roles: List<String>): Int = roles.maxOfOrNull { rankOf(it) } ?: 0
    fun canSee(viewerRank: Int, personRoles: List<String>) = rankOf(personRoles.ifEmpty { listOf("WAITER") }) <= viewerRank
}

/** A group of people in the schedule ("Kitchen", "Waiters"...), in the order a rota reads: the people who work shifts first. */
internal data class StaffGroup(val key: String, val label: String, val order: Int)

internal fun staffGroupOf(roles: List<String>): StaffGroup {
    val role = roles.maxByOrNull { ShiftVisibility.rankOf(it) }
    return when (role?.let(ShiftVisibility::code)) {
        null -> StaffGroup("TEAM", "Team", 50)
        "MANAGER" -> StaffGroup("MANAGER", "Managers", 0)
        "KITCHEN" -> StaffGroup("KITCHEN", "Kitchen", 1)
        "WAITER" -> StaffGroup("WAITER", "Waiters", 2)
        "ADMIN" -> StaffGroup("ADMIN", "Admins", 10)
        "CO_OWNER" -> StaffGroup("CO_OWNER", "Co-owners", 11)
        "OWNER" -> StaffGroup("OWNER", "Owners", 12)
        "VIEWER" -> StaffGroup("VIEWER", "Viewers", 13)
        "SUPER_ADMIN", "CO_SUPER_ADMIN" -> StaffGroup("PLATFORM", "Super admins", 14)
        else -> StaffGroup(ShiftVisibility.code(role), role, 3)
    }
}

/** Groups people usually not on the rota start folded away when nobody in them works that week. */
internal fun StaffGroup.usuallyOnRota() = order < 10

/** One shift the planner will add. */
internal data class PlannedShift(val userId: String, val name: String, val date: LocalDate, val start: Instant, val end: Instant, val notes: String?)

/** What a plan would do: the shifts to add, and the ones skipped (in the past, or the person already works then). */
internal data class PlanPreview(val shifts: List<PlannedShift>, val alreadyWorking: List<PlannedShift>, val past: Int)

/**
 * Every [people] × [dates] shift from [start] to [end] (the next day when it ends earlier), minus the ones that end in
 * the past or overlap a shift the person already has in [existing].
 */
internal fun planShifts(
    people: List<ShiftStaff>, dates: List<LocalDate>, start: LocalTime, end: LocalTime, notes: String?, zone: TimeZone,
    existing: List<ShiftItem>, now: Instant = Clock.System.now()
): PlanPreview {
    val busy = existing.filter { it.status != "CANCELLED" && it.status != "MISSED" }.groupBy { it.userId }
    val planned = mutableListOf<PlannedShift>()
    val clashing = mutableListOf<PlannedShift>()
    var past = 0
    for (date in dates.distinct().sorted()) {
        val from = runCatching { LocalDateTime(date, start).toInstant(zone) }.getOrNull() ?: continue
        val to = runCatching { LocalDateTime(if (end <= start) date.plus(DatePeriod(days = 1)) else date, end).toInstant(zone) }.getOrNull() ?: continue
        for (person in people) {
            if (to <= now) { past++; continue }
            val shift = PlannedShift(person.id, person.name, date, from, to, notes?.trim()?.ifBlank { null })
            val overlaps = busy[person.id].orEmpty().any { item ->
                val s = item.start?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return@any false
                val e = (item.scheduledEnd ?: item.endedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: now
                s < to && e > from
            }
            if (overlaps) clashing += shift else planned += shift
        }
    }
    return PlanPreview(planned, clashing, past)
}

/** The days from [start] to [last] that fall on the ticked [weekdays] (0 = Monday). */
internal fun daysFrom(start: LocalDate, weekdays: Set<Int>, last: LocalDate): List<LocalDate> =
    generateSequence(start) { it.plus(DatePeriod(days = 1)) }.takeWhile { it <= last }.filter { it.dayOfWeek.ordinal in weekdays }.toList()

internal fun LocalDate.weekStart(): LocalDate = plus(DatePeriod(days = -dayOfWeek.ordinal))

/** When an existing shift started, as a local time (for "same times as..."). */
internal fun ShiftItem.localStart(zone: TimeZone): LocalTime? = start?.let { runCatching { Instant.parse(it).toLocalDateTime(zone).time }.getOrNull() }
