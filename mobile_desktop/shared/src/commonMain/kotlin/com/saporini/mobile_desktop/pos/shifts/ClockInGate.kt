package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.BottomToast
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.session.SessionManager
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalTime
import org.koin.compose.koinInject

// Clock in on the spot (decisions 1 and 2, MOCK while the screens are looked at, 2026-12-02): the first work action in the POS
// or on the kitchen display (seat a table, start an order, add dishes, take a payment, move a kitchen ticket) of someone paid
// for their time who isn't clocked in opens one small window with one button, "Clock in as <name>". Closing it doesn't start
// the action. If the clock-in can't happen (no internet, refused, a phone off the restaurant's Wi-Fi) the action goes on and
// the app says why. Office work (Admin Hub, Inventory, Statistics) never asks.
internal object ClockInGate {
    internal data class Ask(val what: String, val proceed: () -> Unit)

    var asking by mutableStateOf<Ask?>(null)

    /** True when the next work action would open the window (not clocked in, or on a break). */
    fun wouldAsk(): Boolean {
        val m = ShiftMock
        if (!m.on || m.actAsOwner) return false
        if (m.clockedInAt != null && m.breakSince == null) return false
        return !(m.clockedInAt == null && (m.gate == GateCase.OFF_WIFI || m.gate == GateCase.PHONES_OFF))
    }

    /** [what] finishes "End your break and …": "start the order", "seat the table", "take the payment". */
    fun before(what: String, proceed: () -> Unit) {
        val m = ShiftMock
        if (!m.on || m.actAsOwner) { proceed(); return }
        if (m.clockedInAt != null && m.breakSince == null) { proceed(); return }
        if (m.clockedInAt == null && (m.gate == GateCase.OFF_WIFI || m.gate == GateCase.PHONES_OFF)) {
            // Nothing to tap on this phone: the guest never waits, the person is told where to clock in.
            m.notClockedIn = if (m.gate == GateCase.OFF_WIFI) "WIFI" else "PHONES"
            proceed(); return
        }
        asking = Ask(what, proceed)
    }

    /** The one button: clocks in (or ends the break) and lets the action go on. */
    fun clockIn() {
        val ask = asking ?: return
        asking = null
        val m = ShiftMock
        val now = nowTime()
        when {
            m.breakSince != null -> {
                m.breakSince = null
                if (m.today == TodayCase.ON_BREAK || m.today == TodayCase.BREAK_OVER) m.today = TodayCase.ON_DUTY
                m.say("Break ended. You're working again.")
            }
            m.gate == GateCase.NO_INTERNET -> {
                m.waitingSince = now
                m.today = TodayCase.NO_INTERNET
            }
            m.gate == GateCase.REFUSED -> {
                m.notClockedIn = "REFUSED"
                m.today = TodayCase.REFUSED
                m.say("You're not clocked in: you're still clocked in at Blloku. Your manager was told.", warning = true)
            }
            else -> {
                m.clockedInAt = now
                m.notClockedIn = null
                m.today = if (m.gate == GateCase.OTHER_BRANCH) TodayCase.OTHER_BRANCH else TodayCase.ON_DUTY
                m.say(when (m.gate) {
                    GateCase.NOT_PLANNED -> "Clocked in at ${now.hhmm()}. No shift was planned: your manager sees it as not planned."
                    GateCase.OTHER_BRANCH -> "Clocked in at Blloku at ${now.hhmm()}. Its manager was told."
                    GateCase.CLOCKED_OUT -> "Clocked in again at ${now.hhmm()}. Your manager sees it as not planned."
                    else -> "Clocked in at ${now.hhmm()}."
                })
            }
        }
        ask.proceed()
    }
}

/** "Now" in the made-up day: the start of the shift, so every time on screen tells the same story. */
internal fun nowTime(): LocalTime = ShiftMock.shiftStart

/** The person's name as the till shows it. */
internal fun CurrentUserResponse.fullName() = "$firstName $lastName".trim().ifBlank { username }

/** Every window, bar and toast of the step 7 screens, over whatever screen is open (in App.kt). */
@Composable
fun ShiftPreviewHost(navigator: cafe.adriel.voyager.navigator.Navigator?) {
    if (!ShiftMock.on) return
    val user by koinInject<SessionManager>().currentUser.collectAsState()
    val me = user ?: return
    val m = ShiftMock
    val center = org.koin.compose.getKoin().getOrNull<com.saporini.mobile_desktop.notifications.NotificationCenter>()
    // Preview cases' "Open …": the POS on a place, or the Admin Hub on a section (the way a notification opens it).
    val go: (ShiftPlace) -> Unit = { place ->
        when (place) {
            ShiftPlace.MY_SHIFT, ShiftPlace.TABLES -> {
                center?.requestOpen(com.saporini.mobile_desktop.notifications.StaffNotification(
                    id = "mock-go", eventCode = "SHIFT_MINE", title = "", message = "", referenceType = "MOCK_SHIFT",
                    referenceId = if (place == ShiftPlace.TABLES) "TABLES" else "MY_SHIFT", createdAt = "", read = true))
                if (navigator?.lastItem !== com.saporini.mobile_desktop.pos.ui.PosScreen) navigator?.push(com.saporini.mobile_desktop.pos.ui.PosScreen)
            }
            else -> {
                if (place == ShiftPlace.SETTINGS) m.openSettingsShifts = true
                com.saporini.mobile_desktop.notifications.NotificationJump.adminSection = when (place) {
                    ShiftPlace.SETTINGS -> "SETTINGS"
                    ShiftPlace.USERS -> "USERS"
                    else -> "SHIFTS"
                }
                if (navigator?.lastItem !== com.saporini.mobile_desktop.admin.ui.AdminScreen) navigator?.push(com.saporini.mobile_desktop.admin.ui.AdminScreen)
            }
        }
    }

    ClockInGate.asking?.let { GateWindow(it, me) }

    // No internet: once it's back the app clocks the person in from the moment they tapped (here: 8 seconds later).
    LaunchedEffect(m.waitingSince) {
        val since = m.waitingSince ?: return@LaunchedEffect
        delay(8_000)
        if (m.waitingSince == since) {
            m.waitingSince = null
            m.clockedInAt = since
            m.today = TodayCase.BACK_ONLINE
            m.say("You're clocked in since ${since.hhmm()}.")
        }
    }
    // Refused: a reminder every 15 minutes (Settings → Shifts) while it lasts; here every 25 seconds so it can be seen.
    LaunchedEffect(m.notClockedIn) {
        if (m.notClockedIn != "REFUSED") return@LaunchedEffect
        while (m.notClockedIn == "REFUSED") {
            delay(25_000)
            if (m.notClockedIn == "REFUSED") m.tip = "You're still not clocked in. Your hours aren't recorded: clock in now."
        }
    }

    ShiftStrip()
    m.window?.let { ShiftWindowView(it, me, go) { m.window = null } }
    m.over?.let { ShiftWindowView(it, me, go) { m.over = null } }
    BottomToast(m.toast?.first, isWarning = m.toast?.second == true) { m.toast = null }
    BottomToast(m.tip, isTip = true) { m.tip = null }
}

/** Opens a window over another one when one is already open. */
internal fun ShiftMock.open(w: ShiftWindow) { if (window == null) window = w else over = w }

@Composable
private fun ShiftWindowView(w: ShiftWindow, me: CurrentUserResponse, go: (ShiftPlace) -> Unit, onClose: () -> Unit) {
    when (w) {
        ShiftWindow.Cases -> ShiftCasesWindow(me, go, onClose)
        ShiftWindow.Answers -> HoursWindow(HoursTab.ANSWER, null, me, onClose)
        is ShiftWindow.Fix -> FixHoursWindow(w.item, w.forgot, me, onClose)
        is ShiftWindow.AddWorked -> HoursWindow(HoursTab.ADD, w.personId, me, onClose)
        is ShiftWindow.NotWorked -> NotWorkedWindow(w.item, me, onClose)
        is ShiftWindow.Swap -> SwapWindow(w.item, w.kind, onClose)
        is ShiftWindow.History -> HistoryWindow(w.item, onClose)
        ShiftWindow.WorksAt -> WorksAtWindow(onClose)
        ShiftWindow.BreakPick -> BreakPickWindow(onClose)
        ShiftWindow.WorkMore -> WorkMoreWindow(onClose)
        ShiftWindow.LeftAt -> LeftAtWindow(onClose)
    }
}

// ------------------------------------------------------------------------------------------- The clock-in window

@Composable
private fun GateWindow(ask: ClockInGate.Ask, me: CurrentUserResponse) {
    val m = ShiftMock
    val name = me.fullName()
    val onBreak = m.breakSince != null
    val role = me.roles.firstOrNull()?.let { ShiftVisibility.code(it).lowercase().replace('_', ' ').replaceFirstChar { c -> c.uppercase() } }
    AppDialog(
        if (onBreak) "You're on a break" else "Clock in so your hours are recorded",
        onDismiss = { ClockInGate.asking = null }, maxWidth = 460.dp
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(contentAlignment = Alignment.BottomEnd) {
                ShiftAvatar(name, 68.dp)
                Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape)
                    .background(if (onBreak) Kit.Amber else Kit.Grey), Alignment.Center) {
                    Icon(if (onBreak) Icons.Outlined.Coffee else Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = Color.White)
                }
            }
            Text(name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Kit.Ink)
            Text(listOfNotNull(role, if (onBreak) "on a break" else "not clocked in").joinToString(" · "), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        }
        when {
            onBreak -> {
                val since = m.breakSince
                val kind = m.breakKind ?: m.rules.breakKinds.firstOrNull()
                Notice(Icons.Outlined.Coffee, Kit.Amber, "${kind?.name ?: "Break"} since ${since?.hhmm() ?: "—"}",
                    line = "${kind?.let { "${minutesText(it.minutes)} · ${if (it.paid) "paid" else "unpaid"}" } ?: ""}. Working again ends it.")
            }
            m.gate == GateCase.NOT_PLANNED -> Notice(Icons.Outlined.EventBusy, Kit.Amber, "No shift planned today",
                line = "You can still clock in. Your manager sees it as not planned.")
            m.gate == GateCase.OTHER_BRANCH -> Notice(Icons.Outlined.Storefront, Kit.Blue, "This till is at Blloku",
                line = "You'll be clocked in at Blloku. You're not planned here, so its manager is told.")
            m.gate == GateCase.CLOCKED_OUT -> Notice(Icons.Outlined.History, Kit.Amber, "You clocked out at ${m.leftAt}",
                line = "Clocking in again adds time that wasn't planned. Your manager sees it.")
            else -> PlannedLine("Your shift today", "18:00 – 23:00 · Main Branch")
        }
        Surface(onClick = { ClockInGate.clockIn() }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp), color = Kit.Green) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (onBreak) Icons.Outlined.PlayArrow else Icons.AutoMirrored.Outlined.Login, null, Modifier.size(20.dp), tint = Color.White)
                Spacer(Modifier.width(9.dp))
                Text(if (onBreak) "End your break and ${ask.what}" else "Clock in as $name", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = Color.White, maxLines = 1)
            }
        }
        Text(if (onBreak) "Your break ends now." else "Not you? Lock the till first.", Modifier.fillMaxWidth(), fontFamily = Inter(), fontSize = 12.sp,
            color = Kit.Faint, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PlannedLine(title: String, line: String, icon: ImageVector = Icons.Outlined.Schedule, color: Color = Kit.Blue) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = 0.12f)), Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = color)
        }
        Column {
            Text(title, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
            Text(line, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Kit.Ink)
        }
    }
}

// ------------------------------------------------------------------------------- The strip while not clocked in

/**
 * A lasting line at the bottom of the window while the person works but isn't clocked in: no internet (it clocks in by
 * itself when it's back), refused (red, with Clock in), a phone off the restaurant's Wi-Fi or phones switched off (amber).
 */
@Composable
private fun ShiftStrip() {
    val m = ShiftMock
    val kind = when {
        m.waitingSince != null -> "WAITING"
        else -> m.notClockedIn
    }
    val bottomCentre = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
                IntOffset((windowSize.width - popupContentSize.width) / 2, windowSize.height - popupContentSize.height - 22)
        }
    }
    if (kind == null) return
    Popup(popupPositionProvider = bottomCentre, properties = PopupProperties(focusable = false)) {
        AnimatedVisibility(true, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            val (color, icon) = when (kind) {
                "WAITING" -> Kit.Grey to Icons.Outlined.CloudOff
                "REFUSED" -> Kit.Danger to Icons.Outlined.ErrorOutline
                else -> Kit.Amber to if (kind == "WIFI") Icons.Outlined.WifiOff else Icons.Outlined.PhonelinkErase
            }
            val (title, line) = when (kind) {
                "WAITING" -> "No internet: you'll be clocked in when it's back" to "Your time counts from ${m.waitingSince?.hhmm()}, when you tapped."
                "REFUSED" -> "You're not clocked in: your hours aren't recorded" to "You're still clocked in at Blloku. Your manager was told."
                "WIFI" -> "You're not clocked in. Clock in at the restaurant" to "This phone isn't on the restaurant's Wi-Fi."
                else -> "You're not clocked in. Clock in on a till" to "Clocking in from phones is switched off."
            }
            Surface(Modifier.widthIn(max = 640.dp).padding(horizontal = 12.dp), shape = RoundedCornerShape(14.dp), color = Color.White,
                border = BorderStroke(1.dp, color.copy(alpha = 0.45f)), shadowElevation = 10.dp) {
                Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(5.dp).fillMaxHeight().background(color))
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)), Alignment.Center) {
                            Icon(icon, null, Modifier.size(17.dp), tint = color)
                        }
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                            Text(line, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
                        }
                        if (kind == "REFUSED") MiniButton("Clock in", {
                            m.notClockedIn = null; m.clockedInAt = nowTime(); m.today = TodayCase.ON_DUTY
                            m.say("Clocked in at ${nowTime().hhmm()}.")
                        }, icon = Icons.AutoMirrored.Outlined.Login)
                        if (kind == "WIFI" || kind == "PHONES") MiniButton("OK", { m.notClockedIn = null }, color = Kit.Ink, filled = false)
                    }
                }
            }
        }
    }
}
