package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

// MOCK (step 7, screens first, 2026-12-02): every new shift screen agreed in 07-shifts.md's twelve decisions reads this
// in-memory store, so the user can look at each case without the server. Nothing here is sent anywhere. The made-up shifts
// show beside the real ones (their ids start with "mock-") and carry their own facts: late, early, extra time, not planned,
// another branch, past midnight, fixed hours, swaps. Preview cases (ShiftCasesPanel) switch the cases.

/** Early time and whether someone above counted it (decision 4). */
internal enum class EarlyAnswer(val label: String) { WAITING("waiting for a yes"), COUNTED("counted"), NOT_COUNTED("not counted") }

internal enum class SwapKind { TAKE, SWAP }

/** Where a swap is (decision 6): the other person says yes first, then a manager. */
internal enum class SwapStep { ASKED, OTHER_YES, APPROVED, OTHER_NO, MANAGER_NO, NO_ANSWER }

internal data class SwapAsk(val kind: SwapKind, val other: String, val otherShift: String? = null, val step: SwapStep = SwapStep.ASKED,
                            val note: String? = null, val incoming: Boolean = false)

/** One change made to worked hours afterwards (decision 9): what, before, after, who, why, when. */
internal data class ShiftChange(val what: String, val before: String, val after: String, val by: String, val why: String, val whenText: String)

/** What a made-up shift shows beyond its times. */
internal data class ShiftFacts(
    val lateMinutes: Int = 0,
    val earlyMinutes: Int = 0,
    val early: EarlyAnswer? = null,
    val extraMinutes: Int = 0,
    val extraUntil: String? = null,
    val extraWaiting: Boolean = false,
    val notPlanned: Boolean = false,
    // Worked at another branch than the one shown ("From Blloku"), or busy at another one.
    val branch: String? = null,
    // Ends after midnight: the day it ends on, "Sat" (decision 7).
    val endsNextDay: String? = null,
    val normalMinutes: Int = 0,
    val nightMinutes: Int = 0,
    val holidayMinutes: Int = 0,
    val forgotClockOut: Boolean = false,
    val leftAt: String? = null,
    val notClockedIn: Boolean = false,
    val refused: Boolean = false,
    val notWorked: Boolean = false,
    val removed: Boolean = false,
    val paidMonth: Boolean = false,
    val changes: List<ShiftChange> = emptyList(),
    val swap: SwapAsk? = null,
    // The timeline's end for a shift with no planned end (not planned, still open).
    val barEnd: String? = null,
    // The look it has on the calendars, whatever the clock says now.
    val look: ShiftLook? = null
)

/** My shift → Today, one case at a time (decisions 1–5). */
internal enum class TodayCase(val label: String) {
    BEFORE("Before the shift"),
    NOT_IN("Shift started, not clocked in"),
    ON_DUTY("On duty"),
    LATE("Came 40 min late"),
    EARLY_WAITING("Came early, waiting for a yes"),
    EARLY_COUNTED("Came early, counted"),
    EARLY_NOT("Came early, not counted"),
    ENDED("The shift time is over: still working?"),
    EXTRA("Working more (extra time)"),
    EXTRA_WAITING("Staying longer, waiting for a yes"),
    EXTRA_UP("Extra time is up"),
    FORGOT("Forgot to clock out"),
    FIXED("Clock-out set by a manager"),
    ON_BREAK("On a break (breaks on)"),
    BREAK_OVER("The break's time is up"),
    NO_INTERNET("No internet when clocking in"),
    BACK_ONLINE("Internet back: clocked in"),
    REFUSED("Clock-in refused"),
    CLOCKED_OUT("Clocked out at the end"),
    OFF_WIFI("Phone off the restaurant's Wi-Fi"),
    PHONES_OFF("Phones switched off for clocking in"),
    OTHER_BRANCH("Helping at another branch")
}

/** The clock-in window's cases (decisions 1 and 2). */
internal enum class GateCase(val label: String) {
    PLANNED("With a planned shift"),
    NOT_PLANNED("No shift planned today"),
    OTHER_BRANCH("Helping at another branch"),
    ON_BREAK("On a break (breaks on)"),
    NO_INTERNET("No internet, then it's back"),
    REFUSED("Clock-in refused"),
    CLOCKED_OUT("Clocked out at the end"),
    OFF_WIFI("A phone off the restaurant's Wi-Fi"),
    PHONES_OFF("Phones switched off by the owner")
}

/** A kind of break the owner makes (decision 5, needs a review). */
internal data class BreakKind(val id: String, val name: String, val minutes: Int, val paid: Boolean)

internal enum class ReminderTime(val label: String) { OFF("Off"), HOUR("1 hour before"), DAY("1 day before"), TWO_DAYS("2 days before") }

/** A role's two switches (decisions 3 and 4) and who may change them (someone above the role). */
internal data class RoleRule(val code: String, val name: String, val rank: Int, val earlyNeedsYes: Boolean = true, val longerNeedsYes: Boolean = false)

/** Admin Hub → Settings → Shifts, the new parts (all with the agreed defaults). */
internal data class ShiftRules(
    val phonesClockIn: Boolean = true,
    val remindEveryMinutes: Int = 15,
    val lateAfterMinutes: Int = 15,
    val forgotAfterMinutes: Int = 30,
    val forgotNoPlanHours: Int = 12,
    val earlyGraceMinutes: Int = 10,
    val roles: List<RoleRule> = listOf(
        RoleRule("MANAGER", "Managers", 20_000), RoleRule("WAITER", "Waiters", 10_000), RoleRule("KITCHEN", "Kitchen", 5_000),
        RoleRule("CLEANER", "Cleaning", 4_000), RoleRule("EXTRA_WORKER", "Extra workers", 3_000)
    ),
    val breaksOn: Boolean = false,
    val breakKinds: List<BreakKind> = listOf(BreakKind("b1", "Break", 30, paid = false)),
    val swapsNeedManager: Boolean = true,
    val reminder: ReminderTime = ReminderTime.DAY
)

/** A question waiting for a manager (decisions 3, 4, 6, 8, 11). */
internal enum class AskKind { EARLY, EXTRA_ASK, EXTRA_INFO, FORGOT, NOT_IN, SWAP, TAKE, OTHER_BRANCH, REFUSED, REMOVED, EARLY_MANAGER }

internal data class ManagerAsk(
    val id: String, val kind: AskKind, val person: String, val role: String, val title: String, val line: String, val time: String,
    // The role whose rank decides who may answer: someone above it.
    val roleCode: String = "WAITER",
    val shiftId: String? = null,
    val other: String? = null
)

/** What the global host shows over any screen. */
internal sealed interface ShiftWindow {
    data object Cases : ShiftWindow
    data object Answers : ShiftWindow
    /** Fix worked hours of a shift (decision 9); [forgot] = it was never clocked out (decision 3). */
    data class Fix(val item: ShiftItem, val forgot: Boolean = false) : ShiftWindow
    /** A shift someone worked but never clocked in for. */
    data class AddWorked(val personId: String? = null) : ShiftWindow
    data class NotWorked(val item: ShiftItem) : ShiftWindow
    data class Swap(val item: ShiftItem, val kind: SwapKind) : ShiftWindow
    data class History(val item: ShiftItem) : ShiftWindow
    data object WorksAt : ShiftWindow
    data object BreakPick : ShiftWindow
    data object WorkMore : ShiftWindow
    data object LeftAt : ShiftWindow
}

internal object ShiftMock {
    /** Made-up shift cases on screen (the screens phase). */
    var on by mutableStateOf(true)

    // ---- Clock in on the spot (decisions 1, 2)
    /** When this person clocked in today (made up); null = not clocked in. */
    var clockedInAt by mutableStateOf<LocalTime?>(null)
    var gate by mutableStateOf(GateCase.PLANNED)
    /** Waiting for the internet since the tap. */
    var waitingSince by mutableStateOf<LocalTime?>(null)
    /** Why this person isn't clocked in although they work: shown as a bar until it's fixed. */
    var notClockedIn by mutableStateOf<String?>(null)
    var notClockedInCanRetry by mutableStateOf(true)
    /** Owners don't clock in; the preview treats everyone as paid for their time unless this is on. */
    var actAsOwner by mutableStateOf(false)
    /** Signed in with a PIN on a till: floor work yes, fixing hours and settings ask for the password. */
    var actOnPin by mutableStateOf(false)
    /** Looks at the questions as a manager would: a manager's own early time is then for someone above. */
    var viewAsManager by mutableStateOf(false)
    /** The restaurant's time zone, as the shift screens last showed it. */
    var zone by mutableStateOf(TimeZone.currentSystemDefault())

    // ---- My shift → Today
    var today by mutableStateOf(TodayCase.NOT_IN)
    /** The made-up day reads like a story: the shift runs 18:00 – 23:00 and "now" in it is when the person taps. */
    val shiftStart = LocalTime(18, 0)
    val shiftEnd = LocalTime(23, 0)
    var breakKind by mutableStateOf<BreakKind?>(null)
    /** On a break since (breaks on): the next work action asks to end it. */
    var breakSince by mutableStateOf<LocalTime?>(null)
    var leftAt by mutableStateOf("23:05")
    var extraMinutes by mutableStateOf(70)
    var lateBy by mutableStateOf(40)
    var incomingSwap by mutableStateOf<SwapAsk?>(null)

    // ---- Rules (Admin Hub → Settings → Shifts)
    var rules by mutableStateOf(ShiftRules())
    /** "Fix worked hours" given by the owner to this person (decision 3, rule 6; off at the start). */
    var fixPermissionGiven by mutableStateOf(false)

    // ---- Manager questions
    val asks = mutableStateListOf<ManagerAsk>()

    // ---- Made-up shifts
    val facts = mutableStateMapOf<String, ShiftFacts>()
    private val adminShifts = mutableStateListOf<ShiftItem>()
    private val myShifts = mutableStateListOf<ShiftItem>()
    private var madeFor: Triple<LocalDate, String, String>? = null

    // ---- What the global host shows
    var window by mutableStateOf<ShiftWindow?>(null)
    /** A second window over the first (Fix over the answers list, the swap over the details). */
    var over by mutableStateOf<ShiftWindow?>(null)
    var toast by mutableStateOf<Pair<String, Boolean>?>(null)
    var tip by mutableStateOf<String?>(null)
    /** Admin Hub → Shifts opens today's day window when this is set. */
    var openTodayInCalendar by mutableStateOf(false)
    /** The day it opens, counted from today (1 = tomorrow). */
    var openDayOffset by mutableStateOf(0)
    /** Admin Hub → Settings opens on Shifts when this is set. */
    var openSettingsShifts by mutableStateOf(false)

    fun say(message: String, warning: Boolean = false) { toast = message to warning }

    val staff = listOf(
        ShiftStaff("mock-p-dritan", "Dritan Gjoka", listOf("Waiter")),
        ShiftStaff("mock-p-sara", "Sara Basha", listOf("Waiter")),
        ShiftStaff("mock-p-klea", "Klea Dervishi", listOf("Waiter")),
        ShiftStaff("mock-p-luan", "Luan Berisha", listOf("Waiter")),
        ShiftStaff("mock-p-arben", "Arben Hoxha", listOf("Kitchen")),
        ShiftStaff("mock-p-mira", "Mira Leka", listOf("Kitchen")),
        ShiftStaff("mock-p-ilir", "Ilir Marku", listOf("Manager")),
        ShiftStaff("mock-p-olsi", "Olsi Tafa (removed)", listOf("Waiter"))
    )

    /** Someone at another branch who can't be planned here then (decision 8). */
    fun busyElsewhere(day: LocalDate, today: LocalDate): Map<String, String> =
        if (day == today.plus(DatePeriod(days = 1))) mapOf("mock-p-luan" to "Blloku 18:00–23:00") else emptyMap()

    /** The made-up shifts for Admin Hub → Shifts and My shift → Team, around [today]. */
    fun adminItems(zone: TimeZone): List<ShiftItem> {
        ensure(zone, null, null)
        return if (on) adminShifts else emptyList()
    }

    /** The signed-in person's made-up shifts (My shift). */
    fun myItems(zone: TimeZone, userId: String?, userName: String?): List<ShiftItem> {
        ensure(zone, userId, userName)
        return if (on) myShifts else emptyList()
    }

    fun item(id: String): ShiftItem? = adminShifts.firstOrNull { it.id == id } ?: myShifts.firstOrNull { it.id == id }

    fun isMock(item: ShiftItem) = item.id.startsWith("mock-")

    private fun today(zone: TimeZone) = Clock.System.now().toLocalDateTime(zone).date

    private fun ensure(zone: TimeZone, userId: String?, userName: String?) {
        val day = today(zone)
        // Always the signed-in person, so the Admin Hub and My shift share one made-up day (changes aren't wiped).
        val me = org.koin.mp.KoinPlatform.getKoinOrNull()?.getOrNull<com.saporini.mobile_desktop.core.session.SessionManager>()?.currentUser?.value
        val uid = me?.id ?: userId ?: "mock-me"
        val name = me?.let { it.fullName() } ?: userName ?: "You"
        if (madeFor == Triple(day, zone.id, uid)) return
        madeFor = Triple(day, zone.id, uid)
        build(day, zone, uid, name)
    }

    /** Puts every made-up shift back as it started (Preview cases → Start again). */
    fun reset() {
        madeFor = null
        clockedInAt = null; waitingSince = null; notClockedIn = null; today = TodayCase.NOT_IN; breakKind = null; breakSince = null
        leftAt = "23:05"; extraMinutes = 70; incomingSwap = null; rules = ShiftRules(); fixPermissionGiven = false
        gate = GateCase.PLANNED; actAsOwner = false; actOnPin = false; viewAsManager = false; window = null; over = null
        resetAsks()
    }

    fun resetAsks() {
        asks.clear()
        asks += listOf(
            ManagerAsk("a-early", AskKind.EARLY, "Arben Hoxha", "Kitchen", "Arben Hoxha came 40 min early. Count it?",
                "Clocked in at 17:20 for an 18:00 shift. No answer means it isn't counted.", "17:21", roleCode = "KITCHEN", shiftId = "mock-a-arben"),
            ManagerAsk("a-early-m", AskKind.EARLY_MANAGER, "Ilir Marku", "Manager", "Ilir Marku came 25 min early. Count it?",
                "Clocked in at 16:35 for a 17:00 shift. Only an admin or the owner answers a manager's early time.", "16:36",
                roleCode = "MANAGER", shiftId = "mock-a-ilir"),
            ManagerAsk("a-extra", AskKind.EXTRA_ASK, "Mira Leka", "Kitchen", "Mira Leka wants to stay 1 more hour, till 00:00",
                "Kitchen's staying longer needs a yes (Settings → Shifts).", "22:58", roleCode = "KITCHEN"),
            ManagerAsk("a-extra-info", AskKind.EXTRA_INFO, "Klea Dervishi", "Waiter", "Klea Dervishi works 1 more hour, till 18:00",
                "Waiters don't need a yes to stay longer. The shift shows the extra time.", "16:59"),
            ManagerAsk("a-forgot", AskKind.FORGOT, "Mira Leka", "Kitchen", "Mira Leka hasn't clocked out",
                "The shift ended at 16:00. Mira says: left at 16:05.", "16:30", roleCode = "KITCHEN", shiftId = "mock-a-mira"),
            ManagerAsk("a-notin", AskKind.NOT_IN, "Sara Basha", "Waiter", "Sara Basha hasn't clocked in",
                "The shift started at 18:00. Sara was told too.", "18:15", shiftId = "mock-a-sara"),
            ManagerAsk("a-swap", AskKind.SWAP, "Sara Basha", "Waiter", "Sara Basha and Dritan Gjoka want to swap",
                "Sara's Friday 18:00–23:00 for Dritan's Saturday 12:00–18:00. Dritan said yes.", "11:02", other = "Dritan Gjoka"),
            ManagerAsk("a-take", AskKind.TAKE, "Klea Dervishi", "Waiter", "Klea Dervishi gives a Sunday shift to Sara Basha",
                "Sunday 12:00–18:00. Sara said yes.", "09:40", other = "Sara Basha"),
            ManagerAsk("a-branch", AskKind.OTHER_BRANCH, "Luan Berisha", "Waiter", "Luan Berisha from Blloku clocked in here",
                "Not planned at Main Branch today: it shows as a not planned shift.", "18:02", shiftId = "mock-a-luan"),
            ManagerAsk("a-refused", AskKind.REFUSED, "Klea Dervishi", "Waiter", "Klea Dervishi isn't clocked in: the hours aren't recorded",
                "The clock-in was refused at 12:01: still clocked in at Blloku. Klea keeps working.", "12:01"),
            ManagerAsk("a-removed", AskKind.REMOVED, "Olsi Tafa", "Waiter", "Olsi Tafa's 6 shifts next week are gone",
                "Olsi Tafa was removed from the staff. Plan someone else for Mon, Tue, Thu, Fri, Sat and Sun.", "10:15")
        )
    }

    init { resetAsks() }

    private fun build(day: LocalDate, zone: TimeZone, userId: String, userName: String) {
        facts.clear(); adminShifts.clear(); myShifts.clear()
        fun at(d: LocalDate, h: Int, m: Int = 0): String = LocalDateTime(d, LocalTime(h, m)).toInstant(zone).toString()
        fun next(d: LocalDate) = d.plus(DatePeriod(days = 1))
        fun shift(
            id: String, who: String, name: String, status: String, d: LocalDate, ps: Pair<Int, Int>?, pe: Pair<Int, Int>?,
            ws: Pair<Int, Int>?, we: Pair<Int, Int>?, worked: Long = 0, endsNext: Boolean = false, f: ShiftFacts = ShiftFacts(), mine: Boolean = false
        ) {
            val endDay = if (endsNext) next(d) else d
            val item = ShiftItem(
                id = id, version = 1, userId = who, userName = name, status = status,
                scheduledStart = ps?.let { at(d, it.first, it.second) }, scheduledEnd = pe?.let { at(endDay, it.first, it.second) },
                startedAt = ws?.let { at(d, it.first, it.second) }, endedAt = we?.let { at(if (endsNext) endDay else d, it.first, it.second) },
                workedMinutes = worked
            )
            facts[id] = f
            if (mine) myShifts += item else adminShifts += item
        }
        val y = day.minus(DatePeriod(days = 1))
        val y2 = day.minus(DatePeriod(days = 2))
        val y3 = day.minus(DatePeriod(days = 3))
        val t1 = day.plus(DatePeriod(days = 1))
        val t3 = day.plus(DatePeriod(days = 3))
        val t4 = day.plus(DatePeriod(days = 4))
        val t5 = day.plus(DatePeriod(days = 5))
        fun dayName(d: LocalDate) = d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)

        // ---- Admin Hub → Shifts: today
        shift("mock-a-dritan", "mock-p-dritan", "Dritan Gjoka", "OPEN", day, 18 to 0, 23 to 0, 18 to 40, null, worked = 140,
            f = ShiftFacts(lateMinutes = 40, look = ShiftLook.ON_DUTY))
        shift("mock-a-arben", "mock-p-arben", "Arben Hoxha", "OPEN", day, 18 to 0, 23 to 0, 17 to 20, null, worked = 220,
            f = ShiftFacts(earlyMinutes = 40, early = EarlyAnswer.WAITING, look = ShiftLook.ON_DUTY))
        shift("mock-a-klea", "mock-p-klea", "Klea Dervishi", "CLOSED", day, 11 to 0, 17 to 0, 11 to 0, 18 to 10, worked = 430,
            f = ShiftFacts(extraMinutes = 70, extraUntil = "18:10", normalMinutes = 360, look = ShiftLook.WORKED))
        shift("mock-a-mira", "mock-p-mira", "Mira Leka", "OPEN", day, 10 to 0, 16 to 0, 10 to 0, null, worked = 480,
            f = ShiftFacts(forgotClockOut = true, leftAt = "16:05", look = ShiftLook.NO_CLOCK_IN))
        shift("mock-a-sara", "mock-p-sara", "Sara Basha", "SCHEDULED", day, 18 to 0, 23 to 0, null, null,
            f = ShiftFacts(notClockedIn = true, look = ShiftLook.LATE))
        shift("mock-a-luan", "mock-p-luan", "Luan Berisha", "OPEN", day, null, null, 18 to 0, null, worked = 150,
            f = ShiftFacts(notPlanned = true, branch = "Blloku", barEnd = at(day, 23, 0), look = ShiftLook.ON_DUTY))
        shift("mock-a-ilir", "mock-p-ilir", "Ilir Marku", "OPEN", day, 17 to 0, 1 to 0, 16 to 35, null, worked = 260, endsNext = true,
            f = ShiftFacts(earlyMinutes = 25, early = EarlyAnswer.WAITING, endsNextDay = dayName(next(day)), look = ShiftLook.ON_DUTY))
        // Yesterday: past midnight, a fixed clock-out, a removed person's worked shift.
        shift("mock-a-dritan-y", "mock-p-dritan", "Dritan Gjoka", "CLOSED", y, 18 to 0, 2 to 0, 18 to 0, 2 to 0, worked = 480, endsNext = true,
            f = ShiftFacts(endsNextDay = dayName(day), normalMinutes = 240, nightMinutes = 240, look = ShiftLook.WORKED))
        shift("mock-a-klea-y", "mock-p-klea", "Klea Dervishi", "CLOSED", y, 17 to 0, 22 to 0, 17 to 0, 22 to 15, worked = 315,
            f = ShiftFacts(normalMinutes = 300, extraMinutes = 15, look = ShiftLook.WORKED, changes = listOf(
                ShiftChange("Clock-out", "Still clocked in", "22:15", "Ilir Marku", "Forgot to clock out. Left at 22:15 after closing the last tables.", "Yesterday 22:51")
            )))
        shift("mock-a-olsi-y", "mock-p-olsi", "Olsi Tafa (removed)", "CLOSED", y, 12 to 0, 18 to 0, 12 to 0, 18 to 0, worked = 360,
            f = ShiftFacts(removed = true, normalMinutes = 360, look = ShiftLook.WORKED))
        shift("mock-a-arben-y", "mock-p-arben", "Arben Hoxha", "CLOSED", y, 12 to 0, 18 to 0, 11 to 30, 18 to 0, worked = 390,
            f = ShiftFacts(earlyMinutes = 30, early = EarlyAnswer.COUNTED, normalMinutes = 360, look = ShiftLook.WORKED))
        // Two days ago: marked not worked, and one in a paid month to fix.
        shift("mock-a-sara-y2", "mock-p-sara", "Sara Basha", "CLOSED", y2, 12 to 0, 18 to 0, null, null, worked = 0,
            f = ShiftFacts(notWorked = true, look = ShiftLook.MISSED, changes = listOf(
                ShiftChange("Marked as not worked", "Planned 12:00 – 18:00", "Not worked", "Ilir Marku", "Ill: called in the morning.", "${y2.day} ${y2.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} 09:12")
            )))
        shift("mock-a-mira-y3", "mock-p-mira", "Mira Leka", "CLOSED", y3, 10 to 0, 16 to 0, 10 to 0, 16 to 0, worked = 360,
            f = ShiftFacts(paidMonth = true, normalMinutes = 360, look = ShiftLook.WORKED))
        // Coming days.
        shift("mock-a-dritan-t1", "mock-p-dritan", "Dritan Gjoka", "SCHEDULED", t1, 12 to 0, 18 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-a-sara-t1", "mock-p-sara", "Sara Basha", "SCHEDULED", t1, 18 to 0, 23 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-a-arben-t1", "mock-p-arben", "Arben Hoxha", "SCHEDULED", t1, 18 to 0, 23 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-a-sara-t3", "mock-p-sara", "Sara Basha", "SCHEDULED", t3, 18 to 0, 23 to 0, null, null,
            f = ShiftFacts(look = ShiftLook.PLANNED, swap = SwapAsk(SwapKind.SWAP, "Dritan Gjoka", "${dayName(t4)} 12:00–18:00", SwapStep.OTHER_YES)))
        shift("mock-a-dritan-t4", "mock-p-dritan", "Dritan Gjoka", "SCHEDULED", t4, 12 to 0, 18 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-a-klea-t5", "mock-p-klea", "Klea Dervishi", "SCHEDULED", t5, 12 to 0, 18 to 0, null, null,
            f = ShiftFacts(look = ShiftLook.PLANNED, swap = SwapAsk(SwapKind.TAKE, "Sara Basha", step = SwapStep.OTHER_YES)))
        shift("mock-a-mira-t1", "mock-p-mira", "Mira Leka", "SCHEDULED", t1, 10 to 0, 16 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-a-ilir-t1", "mock-p-ilir", "Ilir Marku", "SCHEDULED", t1, 17 to 0, 1 to 0, null, null, endsNext = true,
            f = ShiftFacts(endsNextDay = dayName(next(t1)), look = ShiftLook.PLANNED))

        // ---- My shift (the signed-in person)
        shift("mock-m-today", userId, userName, "OPEN", day, 18 to 0, 23 to 0, 18 to 0, null, worked = 135, mine = true,
            f = ShiftFacts(look = ShiftLook.ON_DUTY))
        shift("mock-m-y", userId, userName, "CLOSED", y, 18 to 0, 2 to 0, 18 to 0, 2 to 0, worked = 480, endsNext = true, mine = true,
            f = ShiftFacts(endsNextDay = dayName(day), normalMinutes = 240, nightMinutes = 240, look = ShiftLook.WORKED))
        shift("mock-m-y2", userId, userName, "CLOSED", y2, 12 to 0, 18 to 0, 11 to 40, 18 to 0, worked = 380, mine = true,
            f = ShiftFacts(earlyMinutes = 20, early = EarlyAnswer.COUNTED, normalMinutes = 360, look = ShiftLook.WORKED))
        shift("mock-m-y3", userId, userName, "CLOSED", y3, 18 to 0, 23 to 0, 18 to 0, 23 to 15, worked = 315, mine = true,
            f = ShiftFacts(normalMinutes = 300, extraMinutes = 15, look = ShiftLook.WORKED, changes = listOf(
                ShiftChange("Clock-out", "Still clocked in", "23:15", "Ilir Marku", "You left after closing the till and forgot to clock out.", "${y3.day} ${y3.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} 23:52"),
                ShiftChange("Clock-in", "18:20", "18:00", "Ilir Marku", "The till was off when you arrived; you started at 18:00.", "${y3.day} ${y3.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} 23:53")
            )))
        shift("mock-m-t1", userId, userName, "SCHEDULED", t1, 12 to 0, 18 to 0, null, null, mine = true, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-m-t3", userId, userName, "SCHEDULED", t3, 18 to 0, 23 to 0, null, null, mine = true, f = ShiftFacts(look = ShiftLook.PLANNED))
        shift("mock-m-t5", userId, userName, "SCHEDULED", t5, 18 to 0, 23 to 0, null, null, mine = true, f = ShiftFacts(look = ShiftLook.PLANNED))
    }

    fun update(id: String, change: (ShiftFacts) -> ShiftFacts) { facts[id] = change(facts[id] ?: ShiftFacts()) }

    /** Someone above the role answers its questions and fixes its hours (the admin is above the manager). */
    fun mayAnswer(viewerRank: Int, roleCode: String) = viewerRank > ShiftVisibility.rankOf(roleCode)

    /** "Fix worked hours": the owner always, others only when the owner gave it (decision 3, rule 6). */
    fun mayFix(viewerRoles: List<String>) = viewerRoles.any { ShiftVisibility.code(it) in setOf("OWNER", "CO_OWNER", "SUPER_ADMIN", "CO_SUPER_ADMIN") } || fixPermissionGiven

    fun startOfDay(day: LocalDate, zone: TimeZone): Instant = day.atStartOfDayIn(zone)

    /** A shift someone worked but never clocked in for (decision 9), added by someone above them. */
    fun addWorked(person: ShiftStaff, day: LocalDate, from: LocalTime, to: LocalTime, by: String, why: String, zone: TimeZone): ShiftItem {
        val start = LocalDateTime(day, from).toInstant(zone)
        val endDay = if (to <= from) day.plus(DatePeriod(days = 1)) else day
        val end = LocalDateTime(endDay, to).toInstant(zone)
        val item = ShiftItem("mock-added-${adminShifts.size}", 1, person.id, person.name, "CLOSED", startedAt = start.toString(), endedAt = end.toString(),
            workedMinutes = (end - start).inWholeMinutes)
        facts[item.id] = ShiftFacts(notPlanned = true, look = ShiftLook.WORKED,
            changes = listOf(ShiftChange("Added worked hours", "No clock-in", "${from.hhmm()} – ${to.hhmm()}", by, why, "Just now")))
        adminShifts += item
        return item
    }

    /** A made-up shift message was clicked: "ANSWERS" opens the questions, "FIX:<id>" that shift, "HISTORY:<id>" its changes. */
    fun openFromNote(ref: String?) {
        when {
            ref == "ANSWERS" -> window = ShiftWindow.Answers
            ref?.startsWith("FIX:") == true -> item(ref.removePrefix("FIX:"))?.let { window = ShiftWindow.Fix(it, forgot = true) }
            ref?.startsWith("HISTORY:") == true -> item(ref.removePrefix("HISTORY:"))?.let { window = ShiftWindow.History(it) }
            else -> Unit
        }
    }

    private var notes = 0

    /** Puts a made-up shift message in the bell and pops it up (decision 10's words). [team] = for the managers. */
    fun notify(title: String, message: String, ref: String, team: Boolean = false, person: String? = null, code: String? = null) {
        val center = org.koin.mp.KoinPlatform.getKoinOrNull()?.getOrNull<com.saporini.mobile_desktop.notifications.NotificationCenter>() ?: return
        center.showLocal(com.saporini.mobile_desktop.notifications.StaffNotification(
            id = "mock-note-${notes++}", eventCode = code ?: if (team) "SHIFT_TEAM" else "SHIFT_MINE", title = title, message = message,
            referenceType = "MOCK_SHIFT", referenceId = ref, createdAt = Clock.System.now().toString(), read = false, personName = person
        ))
    }
}

/** "1h 10m", "40 min". */
internal fun minutesText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}
