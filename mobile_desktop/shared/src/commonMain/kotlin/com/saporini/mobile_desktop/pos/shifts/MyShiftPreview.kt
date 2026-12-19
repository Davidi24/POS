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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.StatusChip
import com.saporini.mobile_desktop.core.components.TextInput
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.core.ui.ScreenSize
import kotlinx.datetime.LocalTime

// POS → My shift → the card for right now, in every case of decisions 1–5 (MOCK while the screens are looked at,
// 2026-12-02). The made-up day runs 18:00 – 23:00; Preview cases picks the case, and the buttons move the story on.

/** Puts the made-up day in [case], with what goes with it (clocked in or not, a break, the strip). */
internal fun ShiftMock.setToday(case: TodayCase) {
    today = case
    waitingSince = null
    breakSince = null
    notClockedIn = null
    clockedInAt = when (case) {
        TodayCase.BEFORE, TodayCase.NOT_IN, TodayCase.OFF_WIFI, TodayCase.PHONES_OFF, TodayCase.NO_INTERNET, TodayCase.REFUSED -> null
        TodayCase.LATE -> LocalTime(18, lateBy)
        TodayCase.EARLY_WAITING, TodayCase.EARLY_COUNTED, TodayCase.EARLY_NOT -> LocalTime(17, 20)
        else -> shiftStart
    }
    when (case) {
        TodayCase.ON_BREAK, TodayCase.BREAK_OVER -> {
            rules = rules.copy(breaksOn = true)
            breakKind = breakKind ?: rules.breakKinds.firstOrNull()
            breakSince = LocalTime(19, 30)
        }
        TodayCase.NO_INTERNET -> waitingSince = shiftStart
        TodayCase.REFUSED -> notClockedIn = "REFUSED"
        TodayCase.OFF_WIFI -> { gate = GateCase.OFF_WIFI }
        TodayCase.PHONES_OFF -> { gate = GateCase.PHONES_OFF; rules = rules.copy(phonesClockIn = false) }
        else -> Unit
    }
    update("mock-m-today") { f ->
        f.copy(
            lateMinutes = if (case == TodayCase.LATE) lateBy else 0,
            earlyMinutes = if (case in setOf(TodayCase.EARLY_WAITING, TodayCase.EARLY_COUNTED, TodayCase.EARLY_NOT)) 40 else 0,
            early = when (case) { TodayCase.EARLY_WAITING -> EarlyAnswer.WAITING; TodayCase.EARLY_COUNTED -> EarlyAnswer.COUNTED
                TodayCase.EARLY_NOT -> EarlyAnswer.NOT_COUNTED; else -> null },
            extraMinutes = if (case in setOf(TodayCase.EXTRA, TodayCase.EXTRA_WAITING, TodayCase.EXTRA_UP)) extraMinutes else if (case == TodayCase.FIXED) 15 else 0,
            extraWaiting = case == TodayCase.EXTRA_WAITING,
            forgotClockOut = case == TodayCase.FORGOT,
            leftAt = if (case == TodayCase.FORGOT) leftAt else null,
            notClockedIn = case == TodayCase.NOT_IN,
            refused = case == TodayCase.REFUSED,
            notPlanned = case == TodayCase.OTHER_BRANCH,
            branch = if (case == TodayCase.OTHER_BRANCH) "Blloku" else null,
            changes = if (case == TodayCase.FIXED) listOf(ShiftChange("Clock-out", "Still clocked in", "23:15", "Ilir Marku",
                "You left after closing the till and forgot to clock out.", "Today 23:48")) else emptyList(),
            look = when (case) {
                TodayCase.BEFORE, TodayCase.OFF_WIFI, TodayCase.PHONES_OFF -> ShiftLook.PLANNED
                TodayCase.NOT_IN, TodayCase.NO_INTERNET, TodayCase.REFUSED -> ShiftLook.LATE
                TodayCase.ON_BREAK, TodayCase.BREAK_OVER -> ShiftLook.ON_BREAK
                TodayCase.FORGOT -> ShiftLook.NO_CLOCK_IN
                TodayCase.FIXED, TodayCase.CLOCKED_OUT -> ShiftLook.WORKED
                else -> ShiftLook.ON_DUTY
            }
        )
    }
}

private data class NowButton(val text: String, val icon: ImageVector, val color: Color, val outlined: Boolean = false, val enabled: Boolean = true,
                             val onClick: () -> Unit)

private data class NowNotice(val icon: ImageVector, val color: Color, val title: String, val line: String?)

/** What the card shows in one case. */
private data class NowView(
    val accent: Color, val chip: String, val chipIcon: ImageVector, val since: String?,
    // The big figure: worked minutes, or a sentence when there's nothing to count.
    val minutes: Long? = null, val big: String? = null, val line: String,
    val pills: List<Triple<String, Color, ImageVector>> = emptyList(),
    val notice: NowNotice? = null, val bar: Boolean = false, val onBreak: Boolean = false,
    val buttons: List<NowButton> = emptyList(), val caption: String? = null, val details: Boolean = true
)

/** The card for right now, as the made-up day has it. */
@Composable
internal fun MockNowCard(modifier: Modifier, size: ScreenSize, onDetails: () -> Unit) {
    val m = ShiftMock
    val v = nowView(m)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        m.incomingSwap?.let { IncomingSwapCard(it) }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border), shadowElevation = 1.dp) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(5.dp).fillMaxHeight().background(v.accent))
                val body: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            StatusChip(v.chip, v.accent, v.chipIcon)
                            v.since?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted) }
                            v.pills.forEach { (text, color, icon) -> FactPill(text, color, icon) }
                        }
                        if (v.minutes != null) MockBigDuration(v.minutes)
                        else v.big?.let { Text(it, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, color = Kit.Ink) }
                        Text(v.line, fontFamily = Inter(), fontSize = 13.sp, lineHeight = 19.sp, color = Kit.Muted)
                        if (v.bar) StoryBar(v.minutes ?: 0, v.onBreak, m)
                        v.notice?.let { Notice(it.icon, it.color, it.title, line = it.line) }
                    }
                }
                val buttons: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        v.buttons.forEach { b -> StoryAction(b) }
                        v.caption?.let { Text(it, Modifier.fillMaxWidth(), fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted, textAlign = TextAlign.Center) }
                        if (v.details) {
                            Text("Shift details", Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(onClick = onDetails).padding(vertical = 6.dp),
                                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green, textAlign = TextAlign.Center)
                        }
                    }
                }
                if (size.isPhone) {
                    Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        body(Modifier.fillMaxWidth()); buttons(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.weight(1f).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        body(Modifier.weight(1f)); buttons(Modifier.width(210.dp))
                    }
                }
            }
        }
    }
}

private fun nowView(m: ShiftMock): NowView {
    val clockIn = NowButton("Clock in", Icons.AutoMirrored.Outlined.Login, Kit.Green) {
        m.setToday(if (m.today == TodayCase.NOT_IN) { m.lateBy = 15; TodayCase.LATE } else TodayCase.ON_DUTY)
        m.say("Clocked in at ${m.clockedInAt?.hhmm() ?: "18:00"}.")
    }
    val clockOut = NowButton("Clock out", Icons.AutoMirrored.Outlined.Logout, Kit.Danger, outlined = true) {
        m.setToday(TodayCase.CLOCKED_OUT); m.say("Clocked out at 23:00. 5h worked today.")
    }
    val breakButton = NowButton("Break", Icons.Outlined.Coffee, Kit.Amber) {
        if (m.rules.breakKinds.size == 1) {
            m.breakKind = m.rules.breakKinds.first(); m.setToday(TodayCase.ON_BREAK); m.say("Break started.")
        } else m.window = ShiftWindow.BreakPick
    }
    val onDutyButtons = listOfNotNull(breakButton.takeIf { m.rules.breaksOn }, clockOut)
    val stillWorking = listOf(
        NowButton("I'll work more", Icons.Outlined.MoreTime, Kit.Purple) { m.window = ShiftWindow.WorkMore },
        NowButton("Clock out", Icons.AutoMirrored.Outlined.Logout, Kit.Danger, outlined = true) { m.setToday(TodayCase.CLOCKED_OUT); m.say("Clocked out.") },
        NowButton("I already left", Icons.Outlined.DirectionsWalk, Kit.Ink, outlined = true) { m.window = ShiftWindow.LeftAt }
    )
    val onDuty = NowView(Kit.Green, "On duty", Icons.Outlined.PlayCircle, "Clocked in at 18:00", minutes = 135,
        line = "Worked so far${if (m.rules.breaksOn) " · breaks 0m" else ""}", bar = true, buttons = onDutyButtons)
    val early = NowView(Kit.Green, "On duty", Icons.Outlined.PlayCircle, "Clocked in at 17:20 · 40 min before your shift", minutes = 175,
        line = "Your shift is 18:00 – 23:00", bar = true, buttons = onDutyButtons)
    val kind = m.breakKind ?: m.rules.breakKinds.firstOrNull()
    val breakLine = "${kind?.name ?: "Break"} · ${kind?.let { "${minutesText(it.minutes)}, ${if (it.paid) "paid" else "unpaid"}" } ?: ""} · since 19:30"
    return when (m.today) {
        TodayCase.BEFORE -> NowView(Kit.Grey, "Off duty", Icons.Outlined.Bedtime, null, big = "You're off duty",
            line = "Your 18:00 – 23:00 shift is today. Clock-in opens 2 hours before.", buttons = listOf(clockIn), caption = "For your 18:00 shift", details = false)
        TodayCase.NOT_IN -> NowView(Kit.Amber, "Not clocked in", Icons.Outlined.HourglassBottom, null, big = "Your shift started at 18:00",
            line = "It's 18:15 and you're not clocked in.",
            notice = NowNotice(Icons.Outlined.NotificationsActive, Kit.Amber, "Your manager was told", "Clock in now so your hours are recorded."),
            buttons = listOf(clockIn), caption = "Late is never refused")
        TodayCase.ON_DUTY -> onDuty
        TodayCase.LATE -> onDuty.copy(since = "Clocked in at 18:${m.lateBy.toString().padStart(2, '0')} · your shift started at 18:00", minutes = 135L - m.lateBy,
            pills = listOf(Triple("${minutesText(m.lateBy)} late", Kit.Amber, Icons.Outlined.HourglassBottom)))
        TodayCase.EARLY_WAITING -> early.copy(pills = listOf(Triple("40 min early · waiting", Kit.Blue, Icons.Outlined.Alarm)),
            notice = NowNotice(Icons.Outlined.Alarm, Kit.Blue, "Your 40 min early waits for a yes", "Someone above you counts it. No answer means it isn't counted."))
        TodayCase.EARLY_COUNTED -> early.copy(pills = listOf(Triple("40 min early · counted", Kit.Green, Icons.Outlined.Alarm)),
            notice = NowNotice(Icons.Outlined.CheckCircle, Kit.Green, "Ilir Marku counted your 40 min early", "It counts with your hours."))
        TodayCase.EARLY_NOT -> early.copy(pills = listOf(Triple("40 min early · not counted", Kit.Grey, Icons.Outlined.Alarm)),
            notice = NowNotice(Icons.Outlined.Info, Kit.Grey, "Your 40 min early isn't counted", "Ilir Marku said no. Your hours count from 18:00."))
        TodayCase.ENDED -> NowView(Kit.Amber, "Shift over", Icons.Outlined.Alarm, "Clocked in at 18:00", minutes = 300,
            line = "Your shift ended at 23:00", bar = true,
            notice = NowNotice(Icons.Outlined.HelpOutline, Kit.Amber, "Your shift ended at 23:00. Are you still working?",
                "No answer in 30 min and your manager is asked to set the time."), buttons = stillWorking)
        TodayCase.EXTRA -> NowView(Kit.Green, "On duty · extra time", Icons.Outlined.MoreTime, "Clocked in at 18:00", minutes = 300L + m.extraMinutes,
            line = "Your shift ended at 23:00. You work till ${extraUntil(m.extraMinutes)}.", bar = true,
            pills = listOf(Triple("+${minutesText(m.extraMinutes)} extra", Kit.Purple, Icons.Outlined.MoreTime)),
            notice = NowNotice(Icons.Outlined.MoreTime, Kit.Purple, "You work till ${extraUntil(m.extraMinutes)}", "Your manager was told. When it's up you're asked again."),
            buttons = listOf(clockOut))
        TodayCase.EXTRA_WAITING -> NowView(Kit.Green, "On duty", Icons.Outlined.PlayCircle, "Clocked in at 18:00", minutes = 300,
            line = "Your shift ended at 23:00", bar = true,
            pills = listOf(Triple("+${minutesText(m.extraMinutes)} · waiting", Kit.Purple, Icons.Outlined.MoreTime)),
            notice = NowNotice(Icons.Outlined.HourglassTop, Kit.Blue, "Staying till ${extraUntil(m.extraMinutes)} waits for a yes",
                "Your role's extra time needs a manager's yes. Until then your hours count to 23:00."), buttons = listOf(clockOut))
        TodayCase.EXTRA_UP -> NowView(Kit.Amber, "Extra time over", Icons.Outlined.Alarm, "Clocked in at 18:00", minutes = 300L + m.extraMinutes,
            line = "You said you'd work till ${extraUntil(m.extraMinutes)}", bar = true,
            pills = listOf(Triple("+${minutesText(m.extraMinutes)} extra", Kit.Purple, Icons.Outlined.MoreTime)),
            notice = NowNotice(Icons.Outlined.HelpOutline, Kit.Amber, "Your extra time ended at ${extraUntil(m.extraMinutes)}. Are you still working?",
                "No answer in 30 min and your manager is asked to set the time."), buttons = stillWorking)
        TodayCase.FORGOT -> NowView(Kit.Danger, "Not clocked out", Icons.Outlined.TimerOff, "Clocked in at 18:00", big = "Your shift ended at 23:00",
            line = "You didn't clock out, so your manager was asked to set the time. Nobody fixes their own hours.",
            notice = NowNotice(Icons.Outlined.DirectionsWalk, Kit.Blue, "You said you left at ${m.leftAt}", "Only a suggestion: your manager sets the real time."),
            buttons = listOf(NowButton("Change what I said", Icons.Outlined.Edit, Kit.Ink, outlined = true) { m.window = ShiftWindow.LeftAt }))
        TodayCase.FIXED -> NowView(Kit.Grey, "Clocked out", Icons.Outlined.TaskAlt, "18:00 – 23:15", minutes = 315,
            line = "Worked today", pills = listOf(Triple("Fixed by Ilir Marku", Kit.Blue, Icons.Outlined.EditNote)),
            notice = NowNotice(Icons.Outlined.EditNote, Kit.Blue, "Ilir Marku set your clock-out to 23:15", "“You left after closing the till and forgot to clock out.”"),
            buttons = listOf(NowButton("See what changed", Icons.Outlined.History, Kit.Blue, outlined = true) {
                ShiftMock.item("mock-m-today")?.let { m.window = ShiftWindow.History(it) }
            }))
        TodayCase.ON_BREAK -> NowView(Kit.Amber, "On break", Icons.Outlined.Coffee, "Clocked in at 18:00", minutes = 90,
            line = "$breakLine · 12 min so far", bar = true, onBreak = true,
            buttons = listOf(NowButton("End break", Icons.Outlined.PlayArrow, Kit.Green) { m.setToday(TodayCase.ON_DUTY); m.say("Break ended. You're working again.") }, clockOut))
        TodayCase.BREAK_OVER -> NowView(Kit.Amber, "On break", Icons.Outlined.Coffee, "Clocked in at 18:00", minutes = 90,
            line = "$breakLine · 32 min so far", bar = true, onBreak = true,
            notice = NowNotice(Icons.Outlined.Coffee, Kit.Amber, "Your break was ${minutesText(kind?.minutes ?: 30)}. Back to work?",
                "Your first work action ends it too."),
            buttons = listOf(NowButton("End break", Icons.Outlined.PlayArrow, Kit.Green) { m.setToday(TodayCase.ON_DUTY); m.say("Break ended. You're working again.") }, clockOut))
        TodayCase.NO_INTERNET -> NowView(Kit.Grey, "Clocking in…", Icons.Outlined.CloudSync, null, big = "Waiting for the internet",
            line = "You tapped Clock in at 18:00. Keep working.",
            notice = NowNotice(Icons.Outlined.CloudOff, Kit.Grey, "No internet: you'll be clocked in when it's back", "Your time counts from 18:00, when you tapped."),
            details = false)
        TodayCase.BACK_ONLINE -> onDuty.copy(notice = NowNotice(Icons.Outlined.CloudDone, Kit.Green, "You're clocked in since 18:00",
            "The internet came back and the app clocked you in."))
        TodayCase.REFUSED -> NowView(Kit.Danger, "Not clocked in", Icons.Outlined.ErrorOutline, null, big = "Your hours aren't recorded",
            line = "Your clock-in at 18:00 was refused.",
            notice = NowNotice(Icons.Outlined.Storefront, Kit.Danger, "You're still clocked in at Blloku",
                "Since 12:00. Your manager was told. You're reminded every 15 min until it's fixed."),
            buttons = listOf(NowButton("Clock in", Icons.AutoMirrored.Outlined.Login, Kit.Green) { m.setToday(TodayCase.ON_DUTY); m.say("Clocked in at 18:00.") }),
            details = false)
        TodayCase.OFF_WIFI -> NowView(Kit.Grey, "Off duty", Icons.Outlined.Bedtime, null, big = "Clock in at the restaurant",
            line = "Your 18:00 – 23:00 shift is today.",
            notice = NowNotice(Icons.Outlined.WifiOff, Kit.Amber, "This phone isn't on the restaurant's Wi-Fi", "Connect to it, or clock in on a till."),
            buttons = listOf(clockIn.copy(enabled = false)), details = false)
        TodayCase.PHONES_OFF -> NowView(Kit.Grey, "Off duty", Icons.Outlined.Bedtime, null, big = "Clock in on a till",
            line = "Your 18:00 – 23:00 shift is today.",
            notice = NowNotice(Icons.Outlined.PhonelinkErase, Kit.Amber, "Clocking in from phones is off", "Clock in on a till, a tablet or the kitchen display."),
            buttons = listOf(clockIn.copy(enabled = false)), details = false)
        TodayCase.OTHER_BRANCH -> onDuty.copy(chip = "On duty at Blloku", chipIcon = Icons.Outlined.Storefront, since = "Clocked in at 18:00 at Blloku",
            pills = listOf(Triple("Not planned", Kit.Amber, Icons.Outlined.EventBusy)),
            notice = NowNotice(Icons.Outlined.Storefront, Kit.Blue, "You're helping at Blloku today",
                "You're not planned there, so its manager was told. All your hours count together in Salary."))
        TodayCase.CLOCKED_OUT -> NowView(Kit.Grey, "Clocked out", Icons.Outlined.TaskAlt, "18:00 – 23:00", minutes = 300,
            line = "Worked today. See you next time.")
    }
}

private fun extraUntil(minutes: Int): String = LocalTime((23 + (minutes / 60)) % 24, minutes % 60).hhmm()

@Composable
private fun MockBigDuration(minutes: Long) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("${minutes / 60}", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp, color = Kit.Ink)
        Text("h", Modifier.padding(start = 2.dp, bottom = 7.dp, end = 10.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Kit.Muted)
        Text("${minutes % 60}".padStart(2, '0'), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp, color = Kit.Ink)
        Text("m", Modifier.padding(start = 2.dp, bottom = 7.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Kit.Muted)
    }
}

/** The made-up shift as a bar from 18:00: worked green, a break amber, extra time purple past the planned end. */
@Composable
private fun StoryBar(worked: Long, onBreak: Boolean, m: ShiftMock) {
    val planned = 300f
    val extra = when (m.today) { TodayCase.EXTRA, TodayCase.EXTRA_UP, TodayCase.EXTRA_WAITING -> m.extraMinutes; else -> 0 }
    val total = planned + extra
    val start = when (m.today) { TodayCase.EARLY_WAITING, TodayCase.EARLY_COUNTED, TodayCase.EARLY_NOT -> -40f; else -> 0f }
    val span = total - start
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(Kit.Tint).drawBehind {
            fun x(min: Float) = size.width * ((min - start) / span).coerceIn(0f, 1f)
            val late = if (m.today == TodayCase.LATE) m.lateBy.toFloat() else 0f
            val upTo = (start + worked + late).coerceAtMost(total)
            if (start < 0) drawRect(Kit.Blue.copy(alpha = if (m.today == TodayCase.EARLY_COUNTED) 0.85f else 0.35f), size = Size(x(0f), size.height))
            drawRect(Kit.Green.copy(alpha = 0.85f), topLeft = Offset(x(maxOf(0f, late)), 0f), size = Size(x(minOf(upTo, planned)) - x(maxOf(0f, late)), size.height))
            if (upTo > planned) drawRect(Kit.Purple.copy(alpha = if (m.today == TodayCase.EXTRA_WAITING) 0.35f else 0.85f),
                topLeft = Offset(x(planned), 0f), size = Size(x(upTo) - x(planned), size.height))
            if (onBreak) drawRect(Kit.Amber, topLeft = Offset(x(90f), 0f), size = Size(x(90f + if (m.today == TodayCase.BREAK_OVER) 32f else 12f) - x(90f), size.height))
            if (extra > 0) drawRect(Color.White, topLeft = Offset(x(planned) - 1.dp.toPx(), 0f), size = Size(2.dp.toPx(), size.height))
        })
        Row(Modifier.fillMaxWidth()) {
            Text(if (start < 0) "17:20" else "18:00", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Muted)
            Spacer(Modifier.weight(1f))
            val left = planned - worked - (if (m.today == TodayCase.LATE) m.lateBy else 0) + (if (start < 0) 40 else 0)
            Text(when {
                extra > 0 -> "${minutesText(extra)} extra"
                left > 0 -> "${hoursText(left.toLong())} left"
                else -> "Shift over"
            }, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = if (extra > 0) Kit.Purple else if (left > 0) Kit.Green else Kit.Amber)
            Spacer(Modifier.weight(1f))
            Text(if (extra > 0) extraUntil(extra) else "23:00", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Kit.Muted)
        }
    }
}

@Composable
private fun StoryAction(b: NowButton) {
    Surface(
        onClick = b.onClick, enabled = b.enabled, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(10.dp),
        color = if (b.outlined) Color.White else if (b.enabled) b.color else Kit.Border,
        border = if (b.outlined) BorderStroke(1.dp, b.color.copy(alpha = 0.45f)) else null
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(b.icon, null, Modifier.size(19.dp), tint = if (b.outlined) b.color else if (b.enabled) Color.White else Kit.Faint)
            Spacer(Modifier.width(8.dp))
            Text(b.text, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (b.outlined) b.color else if (b.enabled) Color.White else Kit.Faint)
        }
    }
}

/** Someone asks this person to take their shift or swap (decision 6): Yes / No, then the steps. */
@Composable
private fun IncomingSwapCard(s: SwapAsk) {
    val m = ShiftMock
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Purple.copy(alpha = 0.35f)),
        shadowElevation = 1.dp) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(Kit.Purple))
            Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShiftAvatar(s.other, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(if (s.kind == SwapKind.TAKE) "${s.other} asks you to take a shift" else "${s.other} asks to swap shifts with you",
                            fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Kit.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (s.kind == SwapKind.TAKE) "Friday 18:00 – 23:00 · Waiter" else "Their Friday 18:00 – 23:00 for your ${s.otherShift ?: "Saturday 12:00 – 18:00"}",
                            fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
                    }
                    if (s.step == SwapStep.ASKED) {
                        MiniButton("No", { m.incomingSwap = s.copy(step = SwapStep.OTHER_NO); m.say("You said no. The shift stays ${s.other.substringBefore(' ')}'s.") },
                            color = Kit.Danger, filled = false)
                        MiniButton("Yes", { m.incomingSwap = s.copy(step = SwapStep.OTHER_YES); m.say("You said yes. A manager answers next.") }, icon = Icons.Outlined.Check)
                    } else {
                        Text("Close", Modifier.clip(RoundedCornerShape(6.dp)).clickable { m.incomingSwap = null }.padding(6.dp),
                            fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Muted)
                    }
                }
                s.note?.let {
                    Text("“$it”", Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Kit.Canvas).padding(horizontal = 10.dp, vertical = 7.dp),
                        fontFamily = Inter(), fontSize = 12.sp, color = Kit.Ink)
                }
                if (s.step != SwapStep.ASKED) SwapSteps(s, mine = false)
                else Text("Only people in the same role who are free then are asked. A manager says yes after you.", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Faint)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ Small windows

/** Break → which kind (only when the owner made more than one; decision 5). */
@Composable
internal fun BreakPickWindow(onClose: () -> Unit) {
    val m = ShiftMock
    var pick by remember { mutableStateOf(m.rules.breakKinds.firstOrNull()) }
    AppDialog("Take a break", onClose, maxWidth = 440.dp, subtitle = "Pick the kind of break", buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton("Start the break", { m.breakKind = pick; m.setToday(TodayCase.ON_BREAK); m.say("${pick?.name ?: "Break"} started."); onClose() },
            icon = Icons.Outlined.Coffee, enabled = pick != null)
    }) {
        m.rules.breakKinds.forEach { k ->
            PickCard(k.name, "${minutesText(k.minutes)} · ${if (k.paid) "paid" else "unpaid"}", pick == k, { pick = k }, Modifier.fillMaxWidth(),
                icon = if (k.minutes >= 30) Icons.Outlined.Restaurant else Icons.Outlined.Coffee)
        }
        Text("You're told when its time is up.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
    }
}

/** "I'll work more": 30 min, 1 hour or 2 hours (decision 3). */
@Composable
internal fun WorkMoreWindow(onClose: () -> Unit) {
    val m = ShiftMock
    var minutes by remember { mutableStateOf(60) }
    val needsYes = m.rules.roles.firstOrNull { it.code == "WAITER" }?.longerNeedsYes == true
    AppDialog("How much longer?", onClose, maxWidth = 440.dp, subtitle = "Your shift ended at 23:00", buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton(if (needsYes) "Ask to stay" else "Work more", {
            m.extraMinutes = minutes
            m.setToday(if (needsYes) TodayCase.EXTRA_WAITING else TodayCase.EXTRA)
            m.say(if (needsYes) "Asked. A manager answers." else "You work till ${extraUntil(minutes)}. Your manager was told.")
            onClose()
        }, icon = Icons.Outlined.MoreTime)
    }) {
        listOf(30 to "Till 23:30", 60 to "Till 00:00", 120 to "Till 01:00").forEach { (min, line) ->
            PickCard(minutesText(min), line, minutes == min, { minutes = min }, Modifier.fillMaxWidth(), icon = Icons.Outlined.MoreTime)
        }
        Notice(if (needsYes) Icons.Outlined.HourglassTop else Icons.Outlined.NotificationsActive, if (needsYes) Kit.Blue else Kit.Grey,
            if (needsYes) "Your role's extra time needs a yes" else "Your manager is told",
            line = if (needsYes) "Until a manager says yes, your hours count to 23:00." else "When it's up you're asked again.")
    }
}

/** "I already left": a time the manager sees as a suggestion (decision 3, rule 2). */
@Composable
internal fun LeftAtWindow(onClose: () -> Unit) {
    val m = ShiftMock
    var time by remember { mutableStateOf(m.leftAt) }
    val ok = Regex("([01]\\d|2[0-3]):[0-5]\\d").matches(time)
    AppDialog("When did you leave?", onClose, maxWidth = 440.dp, subtitle = "Your shift ended at 23:00", buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton("Send", { m.leftAt = time; m.setToday(TodayCase.FORGOT); m.say("Sent. Your manager sets the time."); onClose() },
            icon = Icons.Outlined.Send, enabled = ok)
    }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("23:00", "23:05", "23:15", "23:30").forEach { t ->
                Text(t, Modifier.clip(RoundedCornerShape(50)).background(if (time == t) Kit.GreenSoft else Color.White)
                    .border(1.dp, if (time == t) Kit.Green else Kit.Border, RoundedCornerShape(50)).clickable { time = t }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (time == t) Kit.Green else Kit.Ink)
            }
        }
        TextInput(time, { time = it.take(5) }, Modifier.fillMaxWidth(), label = "I left at", placeholder = "HH:mm", icon = Icons.Outlined.Schedule,
            problem = if (ok || time.isEmpty()) null else "Write it as 22:00")
        Text("Only a suggestion: your manager sets the real time.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
    }
}
