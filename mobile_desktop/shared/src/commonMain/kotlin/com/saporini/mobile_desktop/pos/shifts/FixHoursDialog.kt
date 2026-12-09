@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.FieldPair
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.LocalNarrowDialog
import com.saporini.mobile_desktop.core.components.SearchableSelect
import com.saporini.mobile_desktop.core.components.TextInput
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.session.signedInWithPin
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

// Fixing worked hours after a shift (decisions 3 and 9; MOCK while the screens are looked at, 2026-12-02): clock-in and
// clock-out times, breaks when breaks are on, a shift worked but never clocked in for, marking a shift "not worked". The plan
// can't change once the shift started; a reason is always written; the person sees each change on the shift; nobody fixes
// their own; "Fix worked hours" is the owner's, and others' only when the owner gives it; it needs the password.

private val TimeFormat = Regex("([01]\\d|2[0-3]):[0-5]\\d")

private fun minutesOf(t: String): Int? = if (TimeFormat.matches(t)) t.take(2).toInt() * 60 + t.drop(3).toInt() else null
private fun timeOrNull(t: String): LocalTime? = minutesOf(t)?.let { LocalTime(it / 60, it % 60) }

/** From [from] to [to], to the next day when it ends earlier. */
private fun span(from: String, to: String): Int? {
    val a = minutesOf(from) ?: return null
    val b = minutesOf(to) ?: return null
    return if (b > a) b - a else b + 24 * 60 - a
}

/** Why this person can't fix these hours, or null when they can. */
@Composable
private fun FixRefusal(item: ShiftItem, me: CurrentUserResponse, what: String): Boolean {
    val m = ShiftMock
    val own = item.userId == me.id || item.id.startsWith("mock-m-")
    when {
        own -> Notice(Icons.Outlined.Block, Kit.Danger, "Nobody fixes their own hours", line = "Someone above you fixes them, and you see what they changed.")
        !m.mayFix(me.roles) -> Notice(Icons.Outlined.Lock, Kit.Amber, "You can't $what",
            line = "It needs “Fix worked hours”. The owner gives it in Users.")
        m.actOnPin || signedInWithPin(me) -> Notice(Icons.Outlined.Password, Kit.Blue, "Sign in with your password to $what",
            line = "A PIN does the floor work; fixing hours needs the password.") {
            MiniButton("Use your password", { m.say("You'd sign in with your password here.") }, icon = Icons.Outlined.Key)
        }
        else -> return false
    }
    return true
}

@Composable
internal fun FixHoursWindow(item: ShiftItem, forgot: Boolean, me: CurrentUserResponse, onClose: () -> Unit) {
    val m = ShiftMock
    val zone = m.zone
    val f = m.facts[item.id] ?: ShiftFacts()
    val first = item.userName.substringBefore(' ')
    val oldIn = item.startedAt?.clock(zone) ?: ""
    val oldOut = item.endedAt?.clock(zone) ?: ""
    var clockIn by remember(item.id) { mutableStateOf(oldIn) }
    var clockOut by remember(item.id) { mutableStateOf(oldOut) }
    var reason by remember(item.id) { mutableStateOf("") }
    val breaks = remember(item.id) { mutableStateListOf<Pair<String, String>>().apply { if (m.rules.breaksOn && item.startedAt != null) add("19:30" to "20:00") } }
    val day = item.start.localDate(zone)
    val refused = FixRefusalState(item, me)
    val valid = TimeFormat.matches(clockIn) && TimeFormat.matches(clockOut)
    val changed = clockIn != oldIn || clockOut != oldOut || (m.rules.breaksOn && breaks.toList() != listOf("19:30" to "20:00"))
    val before = item.workedMinutes.toInt()
    val after = span(clockIn, clockOut)?.minus(breaks.sumOf { (a, b) -> span(a, b) ?: 0 })
    AppDialog(
        if (forgot) "Set the clock-out" else "Fix worked hours", onClose, maxWidth = 600.dp,
        subtitle = listOfNotNull(day?.longDay(), "Main Branch").joinToString(" · "),
        buttons = {
            if (!refused) KitButton("Mark as not worked", { m.over = ShiftWindow.NotWorked(item) }, style = ButtonStyle.DANGER_OUTLINE)
            Spacer(Modifier.weight(1f))
            KitButton(if (refused) "Close" else "Cancel", onClose, style = ButtonStyle.SECONDARY)
            if (!refused) KitButton("Save", {
                val by = me.fullName()
                val news = buildList {
                    if (clockIn != oldIn) add(ShiftChange("Clock-in", oldIn.ifBlank { "No clock-in" }, clockIn, by, reason.trim(), "Just now"))
                    if (clockOut != oldOut) add(ShiftChange("Clock-out", oldOut.ifBlank { "Still clocked in" }, clockOut, by, reason.trim(), "Just now"))
                    if (m.rules.breaksOn && breaks.toList() != listOf("19:30" to "20:00"))
                        add(ShiftChange("Breaks", "19:30 – 20:00", breaks.joinToString(", ") { "${it.first} – ${it.second}" }.ifBlank { "No break" }, by, reason.trim(), "Just now"))
                }
                m.update(item.id) { it.copy(changes = it.changes + news, forgotClockOut = false, leftAt = null,
                    look = if (it.look == ShiftLook.NO_CLOCK_IN || forgot) ShiftLook.WORKED else it.look) }
                m.asks.removeAll { it.shiftId == item.id }
                m.say(if (f.paidMonth) "Saved. The difference goes into the next pay. $first was told." else "Saved. $first sees the change on the shift.")
                onClose()
            }, icon = Icons.Outlined.Check, enabled = valid && changed && reason.isNotBlank())
        }
    ) {
        PersonLine(item.userName, listOfNotNull(f.branch?.let { "From $it" }, "Worked ${hoursText(item.workedMinutes)}").joinToString(" · "), size = 44.dp) {
            LookPill(f.look ?: lookOf(item, Clock.System.now()))
        }
        if (FixRefusal(item, me, if (forgot) "set the clock-out" else "fix worked hours")) return@AppDialog
        // The plan stays as it was: lateness can't be hidden.
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.Canvas).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(17.dp), tint = Kit.Muted)
            Column(Modifier.weight(1f)) {
                Text(if (item.scheduledStart != null) "Planned ${item.scheduledStart.clock(zone)} – ${item.scheduledEnd.clock(zone)}${f.endsNextDay?.let { " ($it)" } ?: ""}"
                     else "Not planned", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                Text("The plan can't change once the shift started. Only the worked hours are fixed.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
            }
        }
        if (f.paidMonth) Notice(Icons.Outlined.Paid, Kit.Amber, "This month is already paid", line = "You can still fix it. The difference goes into the next pay.")
        if (forgot || f.leftAt != null) {
            val said = f.leftAt ?: "17:05"
            Notice(Icons.Outlined.DirectionsWalk, Kit.Blue, "$first says: left at $said", line = "Only a suggestion. You set the real time.") {
                MiniButton("Use $said", { clockOut = said }, icon = Icons.Outlined.Check, filled = clockOut != said, enabled = clockOut != said)
            }
        }
        // The hour picker as when setting a shift, in 5-minute steps since these are real clock times (user, 2026-12-09: "here with selection").
        val planEnd = item.scheduledEnd?.clock(zone)?.let(::timeOrNull)
        FieldPair(
            { mod -> ShiftTimeField("Clocked in", timeOrNull(clockIn), mod, near = item.scheduledStart?.clock(zone)?.let(::timeOrNull), stepMinutes = 5,
                hint = if (oldIn.isNotBlank() && clockIn != oldIn) "Was $oldIn" else null) { clockIn = it.hhmm() } },
            { mod -> ShiftTimeField("Clocked out", timeOrNull(clockOut), mod, near = planEnd ?: timeOrNull(clockIn), stepMinutes = 5,
                hint = when {
                    oldOut.isBlank() && clockOut.isBlank() -> "Never clocked out"
                    oldOut.isNotBlank() && clockOut != oldOut -> "Was $oldOut"
                    minutesOf(clockOut) != null && minutesOf(clockIn) != null && minutesOf(clockOut)!! <= minutesOf(clockIn)!! -> "The next day"
                    else -> null
                }) { clockOut = it.hhmm() } }
        )
        if (m.rules.breaksOn) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Breaks", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                breaks.forEachIndexed { i, (a, b) ->
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Coffee, null, Modifier.padding(bottom = 14.dp).size(17.dp), tint = Kit.Amber)
                        ShiftTimeField("From", timeOrNull(a), Modifier.weight(1f), near = timeOrNull(clockIn), stepMinutes = 5) { breaks[i] = it.hhmm() to b }
                        ShiftTimeField("Until", timeOrNull(b), Modifier.weight(1f), near = timeOrNull(a), stepMinutes = 5) { breaks[i] = a to it.hhmm() }
                        Box(Modifier.padding(bottom = 6.dp).size(34.dp).clip(CircleShape).clickable { breaks.removeAt(i) }, Alignment.Center) {
                            Icon(Icons.Outlined.Close, "Remove", Modifier.size(17.dp), tint = Kit.Muted)
                        }
                    }
                }
                Text("+ Add a break", Modifier.clip(RoundedCornerShape(6.dp)).clickable { breaks.add("" to "") }.padding(4.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green)
            }
        }
        if (valid && changed && after != null) {
            val diff = after - before
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Worked", Modifier.weight(1f), fontFamily = Inter(), fontSize = 13.sp, color = Kit.Muted)
                Text(hoursText(before.toLong()), fontFamily = Inter(), fontSize = 13.sp, color = Kit.Faint)
                Text("  →  ", fontFamily = Inter(), fontSize = 13.sp, color = Kit.Faint)
                Text(hoursText(after.toLong()), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                Spacer(Modifier.width(10.dp))
                FactPill(if (diff >= 0) "+${minutesText(diff)}" else "−${minutesText(-diff)}", if (diff >= 0) Kit.Green else Kit.Danger)
            }
        }
        TextInput(reason, { reason = it.take(500) }, Modifier.fillMaxWidth(), label = "Why", required = true, singleLine = false, minLines = 2,
            placeholder = if (forgot) "e.g. Left after closing the till" else "e.g. The till was off when they arrived")
        Text("$first sees this on the shift: old time, new time, who and why.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        ChangeHistory(f.changes, "Changed before")
    }
}

/** Whether the fix windows only explain why not (no Save then). */
@Composable
private fun FixRefusalState(item: ShiftItem, me: CurrentUserResponse): Boolean {
    val m = ShiftMock
    val own = item.userId == me.id || item.id.startsWith("mock-m-")
    return own || !m.mayFix(me.roles) || m.actOnPin || signedInWithPin(me)
}

/** "Not worked": the shift stays with its history, never deleted. */
@Composable
internal fun NotWorkedWindow(item: ShiftItem, me: CurrentUserResponse, onClose: () -> Unit) {
    val m = ShiftMock
    val zone = m.zone
    var reason by remember(item.id) { mutableStateOf("") }
    val refused = FixRefusalState(item, me)
    val first = item.userName.substringBefore(' ')
    AppDialog("Mark as not worked", onClose, maxWidth = 520.dp, subtitle = item.start.localDate(zone)?.longDay(), buttons = {
        KitButton(if (refused) "Close" else "Cancel", onClose, style = ButtonStyle.SECONDARY)
        if (!refused) KitButton("Mark as not worked", {
            m.update(item.id) { it.copy(notWorked = true, look = ShiftLook.MISSED, forgotClockOut = false, changes = it.changes + ShiftChange("Marked as not worked",
                item.startedAt?.let { s -> "Worked ${s.clock(zone)} – ${item.endedAt?.clock(zone) ?: "…"}" } ?: "Planned ${item.scheduledStart.clock(zone)} – ${item.scheduledEnd.clock(zone)}",
                "Not worked", me.fullName(), reason.trim(), "Just now")) }
            m.asks.removeAll { it.shiftId == item.id }
            m.say("Marked as not worked. $first was told.")
            onClose()
            if ((m.window as? ShiftWindow.Fix)?.item?.id == item.id) m.window = null
        }, style = ButtonStyle.DANGER, enabled = reason.isNotBlank())
    }) {
        PersonLine(item.userName, "Planned ${item.scheduledStart.clock(zone)} – ${item.scheduledEnd.clock(zone)}", size = 44.dp)
        if (FixRefusal(item, me, "mark shifts as not worked")) return@AppDialog
        Notice(Icons.Outlined.History, Kit.Grey, "The shift isn't deleted", line = "It stays on the calendar as not worked, with its history. Its hours don't count.")
        TextInput(reason, { reason = it.take(500) }, Modifier.fillMaxWidth(), label = "Why", required = true, singleLine = false, minLines = 2,
            placeholder = "e.g. Ill, called in the morning")
    }
}

/** A shift someone worked but never clocked in for (the till was broken, the internet was down all day): what's being typed in
 *  Hours → Add worked hours, kept while the window switches between its two parts. */
internal class AddWorkedDraft(person: ShiftStaff, day: LocalDate) {
    var person by mutableStateOf(person)
    var day by mutableStateOf(day)
    // Empty: the manager types the hours worked (user, 2026-12-09: "no predefined hours, you choose").
    var from by mutableStateOf("")
    var to by mutableStateOf("")
    var reason by mutableStateOf("")
    val valid: Boolean get() = TimeFormat.matches(from) && TimeFormat.matches(to) && reason.isNotBlank()
    val fake: ShiftItem get() = ShiftItem("mock-new", 0, person.id, person.name, "CLOSED")
}

private fun addablePeople() = ShiftMock.staff.filterNot { it.name.contains("(removed)") }

@Composable
internal fun rememberAddWorked(personId: String?): AddWorkedDraft {
    val people = addablePeople()
    val today = Clock.System.now().toLocalDateTime(ShiftMock.zone).date
    return remember { AddWorkedDraft(people.firstOrNull { it.id == personId } ?: people.first(), today.minus(DatePeriod(days = 1))) }
}

/** Whether this person may not add these hours (their own, no "Fix worked hours", a PIN sign-in): then only the reason shows. */
@Composable
internal fun addWorkedRefused(d: AddWorkedDraft, me: CurrentUserResponse): Boolean = FixRefusalState(d.fake, me)

internal fun AddWorkedDraft.save(me: CurrentUserResponse) {
    val m = ShiftMock
    m.addWorked(person, day, LocalTime(from.take(2).toInt(), from.drop(3).toInt()), LocalTime(to.take(2).toInt(), to.drop(3).toInt()),
        me.fullName(), reason.trim(), m.zone)
    m.say("Added. ${person.name.substringBefore(' ')} sees it in My shift.")
}

/** Hours → Add worked hours: the form on the left, what will be added on the right (under it in a narrow window). */
@Composable
internal fun AddWorkedPart(d: AddWorkedDraft, me: CurrentUserResponse) {
    if (FixRefusal(d.fake, me, "add worked hours")) return
    val narrow = LocalNarrowDialog.current
    val form: @Composable (Modifier) -> Unit = { mod ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(16.dp)) { AddWorkedForm(d) }
    }
    if (narrow) {
        form(Modifier.fillMaxWidth())
        AddedPreview(d, Modifier.fillMaxWidth())
    } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
        form(Modifier.weight(1f))
        AddedPreview(d, Modifier.width(270.dp))
    }
}

@Composable
private fun AddWorkedForm(d: AddWorkedDraft) {
    val people = addablePeople()
    val today = Clock.System.now().toLocalDateTime(ShiftMock.zone).date
    val days = (0..6).map { today.minus(DatePeriod(days = it)) }
    SearchableSelect(d.person, people, { "${it.name} · ${it.roles.firstOrNull() ?: ""}" }, { d.person = it }, Modifier.fillMaxWidth(), label = "Who",
        icon = Icons.Outlined.Person)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Day", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            days.forEach { day ->
                val on = day == d.day
                Column(Modifier.width(54.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Kit.GreenSoft else Color.White)
                    .border(if (on) 1.5.dp else 1.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(10.dp)).clickable { d.day = day }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (day == today) "Today" else day.weekdayShort(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.sp,
                        color = if (on) Kit.Green else Kit.Muted)
                    Text("${day.day}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (on) Kit.Green else Kit.Ink)
                }
            }
        }
    }
    // The same hour picker as setting a shift (user, 2026-12-09: "a select box, same as when setting a shift"); nothing chosen at first.
    val from = timeOrNull(d.from)
    val until = timeOrNull(d.to)
    FieldPair(
        { mod -> ShiftTimeField("From", from, mod, near = LocalTime(18, 0)) { d.from = it.hhmm() } },
        { mod -> ShiftTimeField("Until", until, mod, near = from, hint = if (crossesMidnight(d.from, d.to)) "The next day" else null) { d.to = it.hhmm() } }
    )
    TextInput(d.reason, { d.reason = it.take(500) }, Modifier.fillMaxWidth(), label = "Why", required = true, singleLine = false, minLines = 3,
        placeholder = "e.g. The till was broken, so nobody could clock in")
}

private fun crossesMidnight(from: String, to: String): Boolean {
    val a = minutesOf(from) ?: return false
    val b = minutesOf(to) ?: return false
    return b <= a
}

/** The shift as it will be added: who (their role's picture), the day, the times on a day's line, and the hours. */
@Composable
private fun AddedPreview(d: AddWorkedDraft, modifier: Modifier) {
    val role = d.person.roles.maxByOrNull { ShiftVisibility.rankOf(it) }
    val a = minutesOf(d.from)
    val b = minutesOf(d.to)
    val worked = span(d.from, d.to)
    val night = crossesMidnight(d.from, d.to)
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Kit.Canvas).border(1.dp, Kit.Border, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoleFace(d.person.name, role, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(d.person.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Kit.Ink, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(role ?: "Team member", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Border))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(d.day.longDay(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Muted)
            Text(if (a != null && b != null) "${d.from} – ${d.to}" else "–", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 24.sp,
                color = Kit.Ink)
            if (night) Text("Ends the next day", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Purple)
        }
        DayLine(a, b)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(worked?.let { hoursText(it.toLong()) } ?: "–", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Kit.Green)
            Text("worked", Modifier.padding(bottom = 3.dp), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null, Modifier.size(15.dp).padding(top = 1.dp), tint = Kit.Faint)
            Text("It shows on the shift as added by you, with the reason. Hours are never counted twice.", fontFamily = Inter(), fontSize = 11.5.sp,
                lineHeight = 16.sp, color = Kit.Muted)
        }
    }
}

/** A day as a line with the hours worked on it; a shift past midnight is shown from noon to noon, so it stays in one piece. */
@Composable
private fun DayLine(from: Int?, to: Int?) {
    val night = from != null && to != null && to <= from
    val origin = if (night) 12 * 60 else 0
    val marks = if (night) listOf("12", "18", "00", "06", "12") else listOf("00", "06", "12", "18", "24")
    val track = Kit.Border
    val fill = Kit.Green
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            if (from != null && to != null) {
                val day = 24 * 60f
                val a = ((from - origin + 24 * 60) % (24 * 60)) / day
                val len = (if (to > from) to - from else to + 24 * 60 - from) / day
                drawRoundRect(fill, topLeft = androidx.compose.ui.geometry.Offset(size.width * a, 0f),
                    size = androidx.compose.ui.geometry.Size((size.width * len).coerceAtLeast(size.height), size.height), cornerRadius = r)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            marks.forEach { Text(it, fontFamily = Inter(), fontSize = 10.sp, color = Kit.Faint, translate = false) }
        }
    }
}

/** Every change made to a shift, for the person and the managers. */
@Composable
internal fun HistoryWindow(item: ShiftItem, onClose: () -> Unit) {
    val m = ShiftMock
    val f = m.facts[item.id] ?: ShiftFacts()
    AppDialog("What was changed", onClose, maxWidth = 540.dp, subtitle = item.start.localDate(m.zone)?.longDay(),
        buttons = { KitButton("Close", onClose, style = ButtonStyle.SECONDARY) }) {
        PersonLine(item.userName, "Planned ${item.scheduledStart.clock(m.zone)} – ${item.scheduledEnd.clock(m.zone)}", size = 40.dp)
        if (f.changes.isEmpty()) Text("Nothing was changed on this shift.", fontFamily = Inter(), fontSize = 13.sp, color = Kit.Muted)
        else ChangeHistory(f.changes, title = null)
    }
}
