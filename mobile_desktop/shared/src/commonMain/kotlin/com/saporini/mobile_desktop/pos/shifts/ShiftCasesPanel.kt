@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.KitSwitch
import com.saporini.mobile_desktop.core.components.LocalNarrowDialog
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter

// Preview cases (MOCK, step 7, screens first, 2026-12-02): every case of the twelve decisions, one click away, so the user can
// look at each before the server is built. Nothing here is saved or sent.

/** Where a case is seen: POS → My shift, POS → Tables, Admin Hub → Shifts / Settings / Users. */
internal enum class ShiftPlace { MY_SHIFT, TABLES, SHIFTS, SETTINGS, USERS }

private enum class CaseGroup(val label: String, val icon: ImageVector, val decisions: String) {
    CLOCK_IN("Clock in on the spot", Icons.AutoMirrored.Outlined.Login, "Decisions 1 and 2"),
    TODAY("My shift today", Icons.Outlined.Today, "Decisions 1 to 5"),
    SWAPS("Swaps", Icons.Outlined.SwapHoriz, "Decision 6"),
    QUESTIONS("Managers' questions", Icons.Outlined.Inbox, "Decisions 3, 4, 6, 8, 11"),
    FIXING("Fixing worked hours", Icons.Outlined.EditNote, "Decisions 3 and 9"),
    CALENDAR("The calendar", Icons.Outlined.CalendarMonth, "Decisions 4, 7, 8"),
    NOTES("Notifications", Icons.Outlined.Notifications, "Decision 10"),
    BRANCHES("Two branches", Icons.Outlined.Storefront, "Decision 8"),
    REMOVED("Someone removed", Icons.Outlined.PersonOff, "Decision 11"),
    SETTINGS("Settings", Icons.Outlined.Tune, "Decisions 2 to 5, 10, 12")
}

@Composable
internal fun ShiftCasesWindow(me: CurrentUserResponse, go: (ShiftPlace) -> Unit, onClose: () -> Unit) {
    var group by remember { mutableStateOf(CaseGroup.CLOCK_IN) }
    val m = ShiftMock
    AppDialog("Preview cases", onClose, maxWidth = 980.dp, height = 800.dp, subtitle = "Shifts, step 7 · made-up data: nothing is saved or sent",
        buttons = {
            KitButton("Start again", { m.reset(); m.say("Every case is back as it started.") }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.RestartAlt)
            Spacer(Modifier.weight(1f))
            KitButton("Done", onClose)
        }) {
        val narrow = LocalNarrowDialog.current
        if (narrow) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CaseGroup.entries.forEach { g -> GroupChip(g, g == group) { group = g } }
            }
            GroupBody(group, me, go, onClose)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CaseGroup.entries.forEach { g -> RailItem(g, g == group) { group = g } }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { GroupBody(group, me, go, onClose) }
            }
        }
    }
}

@Composable
private fun RailItem(g: CaseGroup, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) Kit.GreenSoft else Color.Transparent).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Kit.Green else Kit.Tint), Alignment.Center) {
            Icon(g.icon, null, Modifier.size(16.dp), tint = if (on) Color.White else Kit.Ink)
        }
        Column(Modifier.weight(1f)) {
            Text(g.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (on) Kit.Green else Kit.Ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(g.decisions, fontFamily = Inter(), fontSize = 10.5.sp, color = Kit.Faint, maxLines = 1)
        }
    }
}

@Composable
private fun GroupChip(g: CaseGroup, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) Kit.GreenSoft else Color.White).border(1.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(50))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(g.icon, null, Modifier.size(14.dp), tint = if (on) Kit.Green else Kit.Ink)
        Text(g.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Kit.Green else Kit.Ink)
    }
}

/** A case: what it is, where it shows, and the button that shows it. */
@Composable
private fun CaseLine(title: String, line: String, action: String = "Show", on: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) Kit.GreenSoft else Color.White)
            .border(1.dp, if (on) Kit.Green.copy(alpha = 0.6f) else Kit.Border, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon?.let { Icon(it, null, Modifier.size(18.dp), tint = if (on) Kit.Green else Kit.Muted) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
            Text(line, fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, color = Kit.Muted)
        }
        MiniButton(action, onClick, color = Kit.Green, filled = !on)
    }
}

@Composable
private fun CaseSwitch(title: String, line: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)).clickable { onChange(!checked) }
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
            Text(line, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        }
        KitSwitch(checked, onChange)
    }
}

@Composable
private fun Heading(text: String, line: String? = null) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text.uppercase(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.6.sp, color = Kit.Muted)
        line?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, lineHeight = 17.sp, color = Kit.Muted) }
    }
}

@Composable
private fun GoLine(text: String, place: ShiftPlace, go: (ShiftPlace) -> Unit, onClose: () -> Unit) {
    Surface(onClick = { onClose(); go(place) }, shape = RoundedCornerShape(10.dp), color = Kit.Canvas, border = BorderStroke(1.dp, Kit.Border),
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.OpenInNew, null, Modifier.size(16.dp), tint = Kit.Green)
            Text(text, Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Green)
        }
    }
}

@Composable
private fun GroupBody(group: CaseGroup, me: CurrentUserResponse, go: (ShiftPlace) -> Unit, onClose: () -> Unit) {
    val m = ShiftMock
    when (group) {
        CaseGroup.CLOCK_IN -> {
            Heading("The window before work", "It asks at the first work action in the POS and on the kitchen display: seating a table, starting an order, " +
                "adding dishes, taking a payment, moving a kitchen ticket. Never in the Admin Hub, Inventory or Statistics.")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.Canvas).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (m.clockedInAt != null) Icons.Outlined.CheckCircle else Icons.Outlined.Schedule, null, Modifier.size(18.dp),
                    tint = if (m.clockedInAt != null) Kit.Green else Kit.Amber)
                Text(when {
                    m.actAsOwner -> "Now: you're an owner who isn't paid, never asked."
                    m.clockedInAt != null -> "Now: you're clocked in at ${m.clockedInAt?.hhmm()}. Actions go straight on."
                    else -> "Now: you're not clocked in. The next work action asks."
                }, Modifier.weight(1f), fontFamily = Inter(), fontSize = 13.sp, color = Kit.Ink)
                if (m.clockedInAt != null) MiniButton("Clock me out", { m.setToday(TodayCase.NOT_IN); m.gate = GateCase.PLANNED }, color = Kit.Ink, filled = false)
            }
            GateCase.entries.forEach { case ->
                CaseLine(case.label, gateLine(case), "Show the window".takeUnless { case == GateCase.OFF_WIFI || case == GateCase.PHONES_OFF } ?: "Show",
                    on = m.gate == case, icon = gateIcon(case)) {
                    m.gate = case
                    m.clockedInAt = null; m.notClockedIn = null; m.waitingSince = null; m.breakSince = null; m.actAsOwner = false
                    if (case == GateCase.ON_BREAK) {
                        m.setToday(TodayCase.ON_BREAK)
                    } else if (case == GateCase.PHONES_OFF) m.rules = m.rules.copy(phonesClockIn = false)
                    onClose()
                    ClockInGate.before("start the order") { m.tip = "The order would open now." }
                }
            }
            CaseSwitch("An owner who isn't paid", "Owners don't work shifts, so they're never asked.", m.actAsOwner) { m.actAsOwner = it }
            GoLine("Try it for real: POS → Tables, seat a table or start an order", ShiftPlace.TABLES, go, onClose)
        }
        CaseGroup.TODAY -> {
            Heading("POS → My shift, the card for right now", "Pick a case; the buttons on the card move the story on.")
            listOf(
                "Starting" to listOf(TodayCase.BEFORE, TodayCase.NOT_IN, TodayCase.ON_DUTY, TodayCase.LATE, TodayCase.EARLY_WAITING, TodayCase.EARLY_COUNTED, TodayCase.EARLY_NOT),
                "Ending" to listOf(TodayCase.ENDED, TodayCase.EXTRA, TodayCase.EXTRA_WAITING, TodayCase.EXTRA_UP, TodayCase.FORGOT, TodayCase.FIXED, TodayCase.CLOCKED_OUT),
                "Breaks (when the owner turns them on)" to listOf(TodayCase.ON_BREAK, TodayCase.BREAK_OVER),
                "When clocking in can't happen" to listOf(TodayCase.NO_INTERNET, TodayCase.BACK_ONLINE, TodayCase.REFUSED, TodayCase.OFF_WIFI, TodayCase.PHONES_OFF),
                "Two branches" to listOf(TodayCase.OTHER_BRANCH)
            ).forEach { (title, cases) ->
                Heading(title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cases.forEach { case ->
                        val on = m.today == case
                        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Kit.GreenSoft else Color.White)
                            .border(if (on) 1.5.dp else 1.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(10.dp))
                            .clickable { m.setToday(case); m.say("Shown in POS → My shift.") }.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (on) Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = Kit.Green)
                            Text(case.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Kit.Green else Kit.Ink)
                        }
                    }
                }
            }
            CaseSwitch("Breaks on", "Off: no Break button at all; hours are clock in to clock out.", m.rules.breaksOn) { m.rules = m.rules.copy(breaksOn = it) }
            GoLine("Open POS → My shift", ShiftPlace.MY_SHIFT, go, onClose)
        }
        CaseGroup.SWAPS -> {
            Heading("Asked by someone else", "Shows on top of POS → My shift with Yes and No.")
            CaseLine("Someone asks you to take a shift", "Sara Basha, Friday 18:00 – 23:00.", icon = Icons.Outlined.PersonAddAlt,
                on = m.incomingSwap?.kind == SwapKind.TAKE) { m.incomingSwap = SwapAsk(SwapKind.TAKE, "Sara Basha", incoming = true, note = "Family dinner that evening"); m.say("Shown in POS → My shift.") }
            CaseLine("Someone asks to swap", "Dritan Gjoka: their Friday for your Saturday.", icon = Icons.Outlined.SwapHoriz,
                on = m.incomingSwap?.kind == SwapKind.SWAP) { m.incomingSwap = SwapAsk(SwapKind.SWAP, "Dritan Gjoka", "Saturday 12:00 – 18:00", incoming = true); m.say("Shown in POS → My shift.") }
            Heading("Asking yourself", "From a coming shift in My shift (Shift details), or here.")
            val myShift = m.item("mock-m-t3")
            CaseLine("Ask someone to take my shift", "Only waiters free then; busy ones are greyed with why.", icon = Icons.Outlined.Send) {
                myShift?.let { m.over = ShiftWindow.Swap(it, SwapKind.TAKE) }
            }
            CaseLine("Swap one of mine", "Pick the person, then which of their shifts you take.", icon = Icons.Outlined.SwapHoriz) {
                myShift?.let { m.over = ShiftWindow.Swap(it, SwapKind.SWAP) }
            }
            Heading("Where a swap is", "Sets the step on your shift in 3 days (My shift → Coming up → Shift details).")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwapStep.entries.forEach { step ->
                    val current = m.facts["mock-m-t3"]?.swap?.step == step
                    MiniButton(swapLine(SwapAsk(SwapKind.SWAP, "Dritan Gjoka", step = step), short = true), {
                        m.update("mock-m-t3") { it.copy(swap = SwapAsk(SwapKind.SWAP, "Dritan Gjoka", "Saturday 12:00 – 18:00", step)) }
                        m.say("Set. See it on that shift in My shift.")
                    }, color = Kit.Purple, filled = current)
                }
            }
            CaseSwitch("Swaps need a manager's yes", "On by default. Off: the other person's yes is enough.", m.rules.swapsNeedManager) {
                m.rules = m.rules.copy(swapsNeedManager = it)
            }
        }
        CaseGroup.QUESTIONS -> {
            Heading("Admin Hub → Shifts → Hours → To answer", "Each question also comes as a notification. Someone above the person's role answers.")
            CaseLine("Open the questions", "${m.asks.size} waiting: early time, staying longer, clock-outs, swaps, another branch, refused, removed.",
                "Open", icon = Icons.Outlined.Inbox) { m.over = ShiftWindow.Answers }
            CaseLine("Put every question back", "After answering them all.", "Put back", icon = Icons.Outlined.Replay) { m.resetAsks(); m.say("Every question is back.") }
            CaseSwitch("Look as a manager", "A manager's own early time is then locked: an admin or the owner answers it.", m.viewAsManager) { m.viewAsManager = it }
            CaseSwitch("Signed in with a PIN", "Yes and No still work: a quick answer during the shift.", m.actOnPin) { m.actOnPin = it }
        }
        CaseGroup.FIXING -> {
            Heading("Fix worked hours", "The plan stays as it was; a reason is always written; the person sees each change.")
            m.item("mock-a-mira")?.let { CaseLine("A forgotten clock-out", "Mira Leka says they left at 17:05: “Use it”, or set another time.",
                icon = Icons.Outlined.TimerOff) { m.over = ShiftWindow.Fix(it, forgot = true) } }
            m.item("mock-a-mira-y3")?.let { CaseLine("A shift in a month already paid", "Still fixable: the difference goes into the next pay.", icon = Icons.Outlined.Paid) {
                m.over = ShiftWindow.Fix(it) } }
            m.item("mock-a-dritan-y")?.let { CaseLine("A shift past midnight", "17:00 – 01:00 (next day), night hours counted apart.", icon = Icons.Outlined.Bedtime) {
                m.over = ShiftWindow.Fix(it) } }
            m.item("mock-m-y")?.let { CaseLine("Your own shift", "Nobody fixes their own hours.", icon = Icons.Outlined.Block) { m.over = ShiftWindow.Fix(it) } }
            CaseLine("Add worked hours", "A shift worked without clocking in (the till was broken).", icon = Icons.Outlined.AddTask) { m.over = ShiftWindow.AddWorked() }
            m.item("mock-a-arben-y")?.let { CaseLine("Mark as not worked", "Never deleted: it stays with its history.", icon = Icons.Outlined.EventBusy) {
                m.over = ShiftWindow.NotWorked(it) } }
            m.item("mock-a-klea-y")?.let { CaseLine("What was changed", "Old time, new time, who and why.", icon = Icons.Outlined.History) { m.over = ShiftWindow.History(it) } }
            Heading("Who may")
            CaseSwitch("The owner gave me “Fix worked hours”", "The owner always has it; anyone else only when the owner gives it. You: " +
                if (m.mayFix(me.roles) && !m.fixPermissionGiven) "you have it as an owner." else "off until given.", m.fixPermissionGiven) { m.fixPermissionGiven = it }
            CaseSwitch("Signed in with a PIN", "Fixing hours needs the password.", m.actOnPin) { m.actOnPin = it }
        }
        CaseGroup.CALENDAR -> {
            Heading("Admin Hub → Shifts", "Today's day window has a made-up team: late, early waiting, extra time, not clocked out, not clocked in, " +
                "from Blloku not planned, past midnight. Yesterday: night hours, a fixed clock-out, a removed person.")
            CaseLine("Open today's day window", "Fact pills on each person; a click opens the shift.", "Open", icon = Icons.Outlined.CalendarMonth) {
                m.openTodayInCalendar = true; onClose(); go(ShiftPlace.SHIFTS)
            }
            CaseLine("Busy at another branch", "Tomorrow, + or Add now: Luan works at Blloku 17:00 – 23:00, so is greyed out.", "Open",
                icon = Icons.Outlined.Storefront) { m.openDayOffset = 1; m.openTodayInCalendar = true; onClose(); go(ShiftPlace.SHIFTS) }
            GoLine("Open Admin Hub → Shifts", ShiftPlace.SHIFTS, go, onClose)
        }
        CaseGroup.NOTES -> {
            Heading("Your own shifts", "Told at once; many at once are one message. Bell and phone.")
            NoteLine("You have 20 new shifts", "From Monday 7 to Sunday 27. See them in My shift.", "MY_SHIFT")
            NoteLine("You're on Monday 18:00 – 23:00", "Ilir Marku planned it.", "MY_SHIFT")
            NoteLine("Your Monday shift moved to 19:00", "Now 19:00 – 00:00.", "MY_SHIFT")
            NoteLine("Your Monday shift was cancelled", "18:00 – 23:00 isn't yours any more.", "MY_SHIFT")
            NoteLine("Tomorrow you work 18:00 – 23:00", "A reminder, 1 day before (Settings → Shifts).", "MY_SHIFT")
            NoteLine("Tomorrow's shift changed: now 19:00 – 00:00", "A shift changed after its reminder gets a new message.", "MY_SHIFT")
            NoteLine("Ilir Marku set your clock-out to 23:15", "“You left after closing the till.”", "HISTORY:mock-m-y3")
            NoteLine("Sara Basha asks you to take a shift", "Friday 18:00 – 23:00. Say yes or no in My shift.", "MY_SHIFT")
            Heading("For the managers")
            NoteLine("Sara Basha hasn't clocked in", "The shift started at 17:00.", "ANSWERS", team = true)
            NoteLine("Arben Hoxha came 40 min early. Count it?", "Clocked in at 16:20.", "ANSWERS", team = true)
            NoteLine("Arben Hoxha works 1 more hour, till 00:00", "The shift shows the extra time.", "ANSWERS", team = true)
            NoteLine("Mira Leka hasn't clocked out", "The shift ended at 17:00. Set the time.", "FIX:mock-a-mira", team = true)
            NoteLine("Luan Berisha from Blloku clocked in here", "Not planned at Main Branch today.", "ANSWERS", team = true)
            NoteLine("Olsi Tafa's 6 shifts next week are gone", "Plan someone else.", "ANSWERS", team = true)
            CaseSwitch("Reminders in Profile", "Each person can switch reminders off in Profile → Notifications; changes always come.", true) {
                m.say("In Profile → Notifications the reminders have their own switch.")
            }
        }
        CaseGroup.BRANCHES -> {
            Heading("Several branches, never at the same time")
            CaseLine("Where someone works", "Someone above them picks the branches; each one's planner lists them.", "Open", icon = Icons.Outlined.Storefront) {
                m.over = ShiftWindow.WorksAt
            }
            CaseLine("Helping at another branch", "The clock-in window on a Blloku till.", "Show the window", icon = Icons.Outlined.Login) {
                m.gate = GateCase.OTHER_BRANCH; m.clockedInAt = null; onClose(); ClockInGate.before("start the order") { m.tip = "The order would open now." }
            }
            CaseLine("My shift while helping there", "On duty at Blloku, not planned.", icon = Icons.Outlined.Today) { m.setToday(TodayCase.OTHER_BRANCH); m.say("Shown in POS → My shift.") }
            CaseLine("The calendar", "Luan Berisha from Blloku, not planned, today.", "Open", icon = Icons.Outlined.CalendarMonth) {
                m.openTodayInCalendar = true; onClose(); go(ShiftPlace.SHIFTS)
            }
        }
        CaseGroup.REMOVED -> {
            Heading("Removing someone from the staff", "Their shifts not started yet go; worked shifts, history and Salary stay.")
            GoLine("Admin Hub → Users → a role → ⋮ → Remove: the window says what happens to the shifts", ShiftPlace.USERS, go, onClose)
            NoteLine("Olsi Tafa's 6 shifts next week are gone", "The managers' message: plan someone else.", "ANSWERS", team = true)
            CaseLine("A removed person's worked shift", "Yesterday in the calendar: “Olsi Tafa (removed)”, hours kept.", "Open", icon = Icons.Outlined.PersonOff) {
                m.openTodayInCalendar = true; onClose(); go(ShiftPlace.SHIFTS)
            }
        }
        CaseGroup.SETTINGS -> {
            Heading("Admin Hub → Settings → Shifts", "Phones, reminders, forgotten clock-outs, early and extra time per role, breaks, swaps, shift reminders.")
            GoLine("Open Admin Hub → Settings → Shifts", ShiftPlace.SETTINGS, go, onClose)
            CaseSwitch("Phones can clock in", "On the restaurant's Wi-Fi only. Off: tills, tablets and the kitchen display.", m.rules.phonesClockIn) {
                m.rules = m.rules.copy(phonesClockIn = it)
            }
            CaseSwitch("Breaks on", "Off by default.", m.rules.breaksOn) { m.rules = m.rules.copy(breaksOn = it) }
            Heading("Who gets put on shifts", "Only people who get paid. The owner decides who gets paid: Users → a role → Pay. " +
                "An owner who works some days gets a working role too; someone helping for free gets pay 0.")
            GoLine("Open Admin Hub → Users", ShiftPlace.USERS, go, onClose)
        }
    }
}

@Composable
private fun NoteLine(title: String, line: String, ref: String, team: Boolean = false) {
    CaseLine(title, line, "Send", icon = if (team) Icons.Outlined.Groups else Icons.Outlined.Person) {
        ShiftMock.notify(title, line, ref, team = team)
    }
}

private fun gateLine(case: GateCase) = when (case) {
    GateCase.PLANNED -> "One button with the name. Closing it starts nothing."
    GateCase.NOT_PLANNED -> "It still clocks in; the manager sees “not planned”."
    GateCase.OTHER_BRANCH -> "Clocked in at that branch; its manager is told."
    GateCase.CLOCKED_OUT -> "Working again after clocking out: it asks once more."
    GateCase.ON_BREAK -> "“End your break and start the order”."
    GateCase.NO_INTERNET -> "The order opens; clocked in by itself when it's back (8 s here)."
    GateCase.REFUSED -> "The order opens; a red line, a reminder every 15 min, the manager told."
    GateCase.OFF_WIFI -> "No window: “Clock in at the restaurant”."
    GateCase.PHONES_OFF -> "No window: “Clock in on a till”."
}

private fun gateIcon(case: GateCase) = when (case) {
    GateCase.PLANNED -> Icons.Outlined.Schedule
    GateCase.NOT_PLANNED -> Icons.Outlined.EventBusy
    GateCase.OTHER_BRANCH -> Icons.Outlined.Storefront
    GateCase.CLOCKED_OUT -> Icons.Outlined.History
    GateCase.ON_BREAK -> Icons.Outlined.Coffee
    GateCase.NO_INTERNET -> Icons.Outlined.CloudOff
    GateCase.REFUSED -> Icons.Outlined.ErrorOutline
    GateCase.OFF_WIFI -> Icons.Outlined.WifiOff
    GateCase.PHONES_OFF -> Icons.Outlined.PhonelinkErase
}
