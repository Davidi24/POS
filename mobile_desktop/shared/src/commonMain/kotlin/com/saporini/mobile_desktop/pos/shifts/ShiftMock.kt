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
        ShiftStaff("mock-p-olsi", "Olsi Tafa (removed)", listOf("Waiter")),
        // More people so a busy shift lists more than fits (user, 2026-12-03: "add some more data").
        ShiftStaff("mock-p-erjon", "Erjon Shehu", listOf("Waiter")),
        ShiftStaff("mock-p-blerta", "Blerta Kola", listOf("Waiter")),
        ShiftStaff("mock-p-redi", "Redi Hasa", listOf("Waiter")),
        ShiftStaff("mock-p-ornela", "Ornela Pjetri", listOf("Waiter")),
        ShiftStaff("mock-p-genti", "Genti Rama", listOf("Kitchen")),
        ShiftStaff("mock-p-elona", "Elona Meta", listOf("Kitchen")),
        ShiftStaff("mock-p-besnik", "Besnik Duka", listOf("Kitchen")),
        ShiftStaff("mock-p-dafina", "Dafina Lleshi", listOf("Cleaner"))
    )

    /** Someone at another branch who can't be planned here then (decision 8). */
    fun busyElsewhere(day: LocalDate, today: LocalDate): Map<String, String> =
        if (day == today.plus(DatePeriod(days = 1))) mapOf("mock-p-luan" to "Blloku 17:00–23:00") else emptyMap()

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
                "Clocked in at 16:20 for a 17:00 shift. No answer means it isn't counted.", "16:21", roleCode = "KITCHEN", shiftId = "mock-a-arben"),
            ManagerAsk("a-early-m", AskKind.EARLY_MANAGER, "Ilir Marku", "Manager", "Ilir Marku came 25 min early. Count it?",
                "Clocked in at 16:35 for a 17:00 shift. Only an admin or the owner answers a manager's early time.", "16:36",
                roleCode = "MANAGER", shiftId = "mock-a-ilir"),
            ManagerAsk("a-extra", AskKind.EXTRA_ASK, "Arben Hoxha", "Kitchen", "Arben Hoxha wants to stay 1 more hour, till 00:00",
                "Kitchen's staying longer needs a yes (Settings → Shifts).", "22:58", roleCode = "KITCHEN"),
            ManagerAsk("a-extra-info", AskKind.EXTRA_INFO, "Klea Dervishi", "Waiter", "Klea Dervishi works 1 more hour, till 18:00",
                "Waiters don't need a yes to stay longer. The shift shows the extra time.", "16:59"),
            ManagerAsk("a-forgot", AskKind.FORGOT, "Mira Leka", "Kitchen", "Mira Leka hasn't clocked out",
                "The shift ended at 17:00. Mira says: left at 17:05.", "17:30", roleCode = "KITCHEN", shiftId = "mock-a-mira"),
            ManagerAsk("a-notin", AskKind.NOT_IN, "Sara Basha", "Waiter", "Sara Basha hasn't clocked in",
                "The shift started at 17:00. Sara was told too.", "17:15", shiftId = "mock-a-sara"),
            ManagerAsk("a-swap", AskKind.SWAP, "Sara Basha", "Waiter", "Sara Basha and Dritan Gjoka want to swap",
                "Sara's Sunday 17:00–23:00 for Dritan's Monday 09:00–17:00. Dritan said yes.", "11:02", other = "Dritan Gjoka"),
            ManagerAsk("a-take", AskKind.TAKE, "Klea Dervishi", "Waiter", "Klea Dervishi gives a Tuesday shift to Sara Basha",
                "Tuesday 09:00–17:00. Sara said yes.", "09:40", other = "Sara Basha"),
            ManagerAsk("a-branch", AskKind.OTHER_BRANCH, "Luan Berisha", "Waiter", "Luan Berisha from Blloku clocked in here",
                "Not planned at Main Branch today: it shows as a not planned shift.", "17:02", shiftId = "mock-a-luan"),
            ManagerAsk("a-refused", AskKind.REFUSED, "Klea Dervishi", "Waiter", "Klea Dervishi isn't clocked in: the hours aren't recorded",
                "The clock-in was refused at 09:01: still clocked in at Blloku. Klea keeps working.", "09:01"),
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

        val t2 = day.plus(DatePeriod(days = 2))
        // The made-up week runs two usual shifts that meet (user, 2026-12-03: "when the morning finishes the afternoon starts"):
        // Morning 09:00 – 17:00 and Evening 17:00 – 23:00; the manager closes till 01:00 on busy nights. The saved plans add
        // Demo Waiter, Nora Gashi and Demo Manager on weekday mornings. Everyone has a day or two off.
        val m = (9 to 0) to (17 to 0)
        val e = (17 to 0) to (23 to 0)
        val people = staff.associate { it.id.removePrefix("mock-p-") to it.name }
        fun late(t: Pair<Int, Int>, minutes: Int) = (t.first * 60 + t.second + minutes).let { (it / 60) % 24 to it % 60 }
        fun length(part: Pair<Pair<Int, Int>, Pair<Int, Int>>) =
            ((part.second.first * 60 + part.second.second) - (part.first.first * 60 + part.first.second)).toLong()
        /** A plain shift of the rota: worked on the days gone (in [inBy] minutes after the start), planned on the days to come. */
        fun rota(who: String, d: LocalDate, part: Pair<Pair<Int, Int>, Pair<Int, Int>>, inBy: Int = 0, over: Boolean = d < day) {
            val id = "mock-a-$who-${d.day}"
            if (over) shift(id, "mock-p-$who", people.getValue(who), "CLOSED", d, part.first, part.second, late(part.first, inBy), part.second,
                worked = length(part) - inBy, f = ShiftFacts(normalMinutes = (length(part) - inBy).toInt(), look = ShiftLook.WORKED))
            else shift(id, "mock-p-$who", people.getValue(who), "SCHEDULED", d, part.first, part.second, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        }

        // ---- Admin Hub → Shifts: today. Morning: Klea stayed longer, Mira forgot to clock out. Evening: late, early, not in, not planned.
        // Today's evening runs till midnight (user, 2026-12-09: "the second shift lasts today till 12; I want to see a shift that is on right now").
        shift("mock-a-klea", "mock-p-klea", "Klea Dervishi", "CLOSED", day, 9 to 0, 17 to 0, 9 to 0, 18 to 10, worked = 550,
            f = ShiftFacts(extraMinutes = 70, extraUntil = "18:10", normalMinutes = 480, look = ShiftLook.WORKED))
        shift("mock-a-mira", "mock-p-mira", "Mira Leka", "OPEN", day, 9 to 0, 17 to 0, 9 to 0, null, worked = 480,
            f = ShiftFacts(forgotClockOut = true, leftAt = "17:05", look = ShiftLook.NO_CLOCK_IN))
        shift("mock-a-dritan", "mock-p-dritan", "Dritan Gjoka", "OPEN", day, 17 to 0, 0 to 0, 17 to 40, null, worked = 140,
            endsNext = true, f = ShiftFacts(lateMinutes = 40, look = ShiftLook.ON_DUTY))
        shift("mock-a-arben", "mock-p-arben", "Arben Hoxha", "OPEN", day, 17 to 0, 0 to 0, 16 to 20, null, worked = 220,
            endsNext = true, f = ShiftFacts(earlyMinutes = 40, early = EarlyAnswer.WAITING, look = ShiftLook.ON_DUTY))
        shift("mock-a-sara", "mock-p-sara", "Sara Basha", "SCHEDULED", day, 17 to 0, 0 to 0, null, null,
            endsNext = true, f = ShiftFacts(notClockedIn = true, look = ShiftLook.LATE))
        shift("mock-a-luan", "mock-p-luan", "Luan Berisha", "OPEN", day, null, null, 17 to 2, null, worked = 150,
            f = ShiftFacts(notPlanned = true, branch = "Blloku", barEnd = at(next(day), 0, 0), look = ShiftLook.ON_DUTY))
        shift("mock-a-ilir", "mock-p-ilir", "Ilir Marku", "OPEN", day, 17 to 0, 1 to 0, 16 to 35, null, worked = 260, endsNext = true,
            f = ShiftFacts(earlyMinutes = 25, early = EarlyAnswer.WAITING, endsNextDay = dayName(next(day)), look = ShiftLook.ON_DUTY))
        // More of today: three more on the morning (over), and the evening full, on now, one on a break.
        rota("erjon", day, m, over = true); rota("genti", day, m, inBy = 6, over = true); rota("dafina", day, (9 to 0) to (17 to 0), over = true)
        shift("mock-a-blerta", "mock-p-blerta", "Blerta Kola", "OPEN", day, 17 to 0, 0 to 0, 16 to 55, null, worked = 155, endsNext = true, f = ShiftFacts(look = ShiftLook.ON_DUTY))
        shift("mock-a-elona", "mock-p-elona", "Elona Meta", "ON_BREAK", day, 17 to 0, 0 to 0, 17 to 0, null, worked = 120, endsNext = true, f = ShiftFacts(look = ShiftLook.ON_BREAK))
        shift("mock-a-redi", "mock-p-redi", "Redi Hasa", "OPEN", day, 17 to 0, 0 to 0, 17 to 4, null, worked = 146, endsNext = true, f = ShiftFacts(look = ShiftLook.ON_DUTY))
        shift("mock-a-ornela", "mock-p-ornela", "Ornela Pjetri", "OPEN", day, 17 to 0, 0 to 0, 16 to 58, null, worked = 152, endsNext = true, f = ShiftFacts(look = ShiftLook.ON_DUTY))
        shift("mock-a-besnik", "mock-p-besnik", "Besnik Duka", "OPEN", day, 17 to 0, 0 to 0, 17 to 12, null, worked = 138,
            endsNext = true, f = ShiftFacts(lateMinutes = 12, look = ShiftLook.ON_DUTY))
        // Yesterday: a shift past midnight, a fixed clock-out, a removed person's worked shift, early time counted.
        shift("mock-a-dritan-y", "mock-p-dritan", "Dritan Gjoka", "CLOSED", y, 17 to 0, 1 to 0, 17 to 0, 1 to 0, worked = 480, endsNext = true,
            f = ShiftFacts(endsNextDay = dayName(day), normalMinutes = 300, nightMinutes = 180, look = ShiftLook.WORKED))
        shift("mock-a-klea-y", "mock-p-klea", "Klea Dervishi", "CLOSED", y, 17 to 0, 23 to 0, 17 to 0, 23 to 15, worked = 375,
            f = ShiftFacts(normalMinutes = 360, extraMinutes = 15, look = ShiftLook.WORKED, changes = listOf(
                ShiftChange("Clock-out", "Still clocked in", "23:15", "Ilir Marku", "Forgot to clock out. Left at 23:15 after closing the last tables.", "Yesterday 23:51")
            )))
        shift("mock-a-olsi-y", "mock-p-olsi", "Olsi Tafa (removed)", "CLOSED", y, 9 to 0, 17 to 0, 9 to 0, 17 to 0, worked = 480,
            f = ShiftFacts(removed = true, normalMinutes = 480, look = ShiftLook.WORKED))
        shift("mock-a-arben-y", "mock-p-arben", "Arben Hoxha", "CLOSED", y, 9 to 0, 17 to 0, 8 to 30, 17 to 0, worked = 510,
            f = ShiftFacts(earlyMinutes = 30, early = EarlyAnswer.COUNTED, normalMinutes = 480, look = ShiftLook.WORKED))
        rota("sara", y, e, inBy = 2)
        rota("genti", y, m); rota("erjon", y, m, 4); rota("dafina", y, m)
        rota("blerta", y, e); rota("elona", y, e, 3); rota("redi", y, e); rota("besnik", y, e, 9); rota("ornela", y, e)
        // Someone between the shifts: Luan helped through lunch and the early evening yesterday.
        rota("luan", y, (12 to 0) to (20 to 0), inBy = 1)
        // Two days ago: Sara was ill (marked not worked), Luan took the evening.
        shift("mock-a-sara-y2", "mock-p-sara", "Sara Basha", "CLOSED", y2, 17 to 0, 23 to 0, null, null, worked = 0,
            f = ShiftFacts(notWorked = true, look = ShiftLook.MISSED, changes = listOf(
                ShiftChange("Marked as not worked", "Planned 17:00 – 23:00", "Not worked", "Ilir Marku", "Ill: called in the morning.", "${y2.day} ${y2.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} 09:12")
            )))
        rota("klea", y2, m, 3); rota("mira", y2, m); rota("dritan", y2, e); rota("luan", y2, e, 5); rota("arben", y2, e, 1); rota("ilir", y2, e)
        rota("erjon", y2, m); rota("besnik", y2, m, 2); rota("dafina", y2, m); rota("blerta", y2, e); rota("redi", y2, e, 7); rota("ornela", y2, e)
        // Three days ago, in a month already paid.
        shift("mock-a-mira-y3", "mock-p-mira", "Mira Leka", "CLOSED", y3, 9 to 0, 17 to 0, 9 to 0, 17 to 0, worked = 480,
            f = ShiftFacts(paidMonth = true, normalMinutes = 480, look = ShiftLook.WORKED))
        rota("klea", y3, m, 1); rota("dritan", y3, e, 4); rota("sara", y3, e); rota("ilir", y3, e)
        rota("erjon", y3, m); rota("genti", y3, m); rota("blerta", y3, e); rota("elona", y3, e); rota("redi", y3, e, 2)
        // Coming days: Luan is at Blloku tomorrow evening; Sara asks to swap her evening for Dritan's morning; Klea gives a shift away.
        rota("mira", t1, m); rota("klea", t1, e); rota("sara", t1, e); rota("arben", t1, e); rota("luan", t1, (11 to 0) to (15 to 0)); rota("dritan", t1, (10 to 0) to (20 to 0))
        shift("mock-a-ilir-t1", "mock-p-ilir", "Ilir Marku", "SCHEDULED", t1, 17 to 0, 1 to 0, null, null, endsNext = true,
            f = ShiftFacts(endsNextDay = dayName(next(t1)), look = ShiftLook.PLANNED))
        rota("erjon", t1, m); rota("genti", t1, m); rota("blerta", t1, m); rota("dafina", t1, m)
        rota("redi", t1, e); rota("elona", t1, e); rota("besnik", t1, e); rota("ornela", t1, e)
        // Saturday has an afternoon too, 12:00 – 20:00, beside the morning and the evening.
        rota("luan", t2, m); rota("mira", t2, m); rota("dritan", t2, e); rota("klea", t2, (12 to 0) to (20 to 0)); rota("arben", t2, e); rota("ilir", t2, e)
        rota("erjon", t2, m); rota("besnik", t2, m); rota("ornela", t2, (12 to 0) to (20 to 0)); rota("genti", t2, (12 to 0) to (20 to 0))
        rota("blerta", t2, e); rota("redi", t2, e); rota("elona", t2, e); rota("sara", t2, e)
        shift("mock-a-sara-t3", "mock-p-sara", "Sara Basha", "SCHEDULED", t3, 17 to 0, 23 to 0, null, null,
            f = ShiftFacts(look = ShiftLook.PLANNED, swap = SwapAsk(SwapKind.SWAP, "Dritan Gjoka", "${dayName(t4)} 09:00–17:00", SwapStep.OTHER_YES)))
        rota("luan", t3, m); rota("mira", t3, m); rota("dritan", t3, e); rota("arben", t3, e)
        rota("genti", t3, m); rota("ornela", t3, m); rota("blerta", t3, e); rota("redi", t3, e); rota("elona", t3, e)
        shift("mock-a-dritan-t4", "mock-p-dritan", "Dritan Gjoka", "SCHEDULED", t4, 9 to 0, 17 to 0, null, null, f = ShiftFacts(look = ShiftLook.PLANNED))
        rota("mira", t4, m); rota("sara", t4, e); rota("luan", t4, e); rota("arben", t4, e); rota("ilir", t4, e)
        rota("erjon", t4, m); rota("genti", t4, m); rota("blerta", t4, e); rota("besnik", t4, e)
        shift("mock-a-klea-t5", "mock-p-klea", "Klea Dervishi", "SCHEDULED", t5, 9 to 0, 17 to 0, null, null,
            f = ShiftFacts(look = ShiftLook.PLANNED, swap = SwapAsk(SwapKind.TAKE, "Sara Basha", step = SwapStep.OTHER_YES)))
        rota("mira", t5, m); rota("dritan", t5, e); rota("luan", t5, e); rota("arben", t5, e); rota("ilir", t5, e)
        rota("erjon", t5, m); rota("besnik", t5, m); rota("redi", t5, e); rota("ornela", t5, e); rota("elona", t5, e)

        // ---- The weeks around (user, 2026-12-06: "add some shifts, same as the week one, so month and week show the same; I want
        // to compare them"): a plain rota like the made-up week's, from seven weeks back to nine ahead, on the days the cases above
        // don't cover. Each one works mornings one week and evenings the next, with two days off that move along each week; the
        // manager closes Wednesday to Sunday (till 01:00 on Friday and Saturday), the cleaner does weekday mornings, and Saturday has
        // two on 12:00 – 20:00. Done on the days gone (a few minutes late at times), planned on the days to come.
        val rotaPeople = listOf("dritan", "sara", "klea", "luan", "erjon", "blerta", "redi", "ornela", "arben", "mira", "genti", "elona", "besnik")
        val noon = (12 to 0) to (20 to 0)
        fun fill(who: String, d: LocalDate, part: Pair<Pair<Int, Int>, Pair<Int, Int>>, inBy: Int, endsNext: Boolean = false) {
            val id = "mock-f-$who-$d"
            val minutes = if (endsNext) (24 * 60 - (part.first.first * 60 + part.first.second) + part.second.first * 60 + part.second.second).toLong() else length(part)
            // Night hours from 22:00 (as the made-up 17:00 – 01:00 above: 180 of them).
            val night = if (endsNext) 120 + part.second.first * 60 + part.second.second else 0
            if (d < day) shift(id, "mock-p-$who", people.getValue(who), "CLOSED", d, part.first, part.second, late(part.first, inBy), part.second,
                worked = minutes - inBy, endsNext = endsNext,
                f = ShiftFacts(normalMinutes = (minutes - inBy - night).toInt(), nightMinutes = night, endsNextDay = if (endsNext) dayName(next(d)) else null, look = ShiftLook.WORKED))
            else shift(id, "mock-p-$who", people.getValue(who), "SCHEDULED", d, part.first, part.second, null, null, endsNext = endsNext,
                f = ShiftFacts(endsNextDay = if (endsNext) dayName(next(d)) else null, look = ShiftLook.PLANNED))
        }
        val firstMonday = day.minus(DatePeriod(days = 49)).weekStart()
        generateSequence(firstMonday) { next(it) }.takeWhile { it <= day.plus(DatePeriod(days = 63)) }.filter { it < y3 || it > t5 }.forEach { d ->
            val week = ((d.toEpochDays() - firstMonday.toEpochDays()) / 7).toInt()
            val weekday = d.dayOfWeek.ordinal
            rotaPeople.forEachIndexed { i, who ->
                // Two days off in a row, a different pair for each person and moving on a day each week.
                val off = (weekday - i - week).mod(7)
                if (off >= 5) return@forEachIndexed
                val inBy = if ((i + d.day) % 6 == 0) (i + d.day) % 9 + 1 else 0
                val part = when {
                    weekday == 5 && (i + week) % 4 == 1 -> noon
                    (i + week) % 2 == 0 -> m
                    else -> e
                }
                fill(who, d, part, inBy)
            }
            if (weekday >= 2) fill("ilir", d, if (weekday == 4 || weekday == 5) (17 to 0) to (1 to 0) else e, if (d.day % 5 == 0) 3 else 0,
                endsNext = weekday == 4 || weekday == 5)
            if (weekday <= 4) fill("dafina", d, m, 0)
        }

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

    /** Change this shift: the made-up shifts in [ids] get the new hours on [day] (someone already in keeps their start). */
    fun retime(ids: Set<String>, day: LocalDate, start: LocalTime, end: LocalTime, zone: TimeZone) {
        for (i in adminShifts.indices) {
            val item = adminShifts[i]
            if (item.id !in ids) continue
            val (s, e) = retimed(item, day, start, end, zone)
            adminShifts[i] = item.copy(version = item.version + 1, scheduledStart = s, scheduledEnd = e)
        }
    }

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
