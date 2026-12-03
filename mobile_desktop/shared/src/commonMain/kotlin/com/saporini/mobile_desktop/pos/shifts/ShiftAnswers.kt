@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.LocalNarrowDialog
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter

// The managers' questions about shifts (decisions 3, 4, 6, 8, 11; MOCK while the screens are looked at, 2026-12-02): early
// time to count, staying longer, a forgotten clock-out to set, someone not clocked in, swaps, someone from another branch,
// a refused clock-in, a removed person's empty shifts. Each also comes as a notification; this window holds what's still
// open. Only someone above the person's role answers (the admin is above the manager), never the person themselves.

private enum class AskGroup(val label: String, val kinds: Set<AskKind>) {
    ALL("All", AskKind.entries.toSet()),
    TIME("Early and extra", setOf(AskKind.EARLY, AskKind.EARLY_MANAGER, AskKind.EXTRA_ASK, AskKind.EXTRA_INFO)),
    CLOCK("Clocking", setOf(AskKind.FORGOT, AskKind.NOT_IN, AskKind.REFUSED, AskKind.OTHER_BRANCH)),
    SWAPS("Swaps", setOf(AskKind.SWAP, AskKind.TAKE)),
    PLAN("To plan", setOf(AskKind.REMOVED))
}

private fun AskKind.look(): Triple<ImageVector, Color, String> = when (this) {
    AskKind.EARLY, AskKind.EARLY_MANAGER -> Triple(Icons.Outlined.Alarm, Kit.Blue, "Early time")
    AskKind.EXTRA_ASK -> Triple(Icons.Outlined.MoreTime, Kit.Purple, "Staying longer")
    AskKind.EXTRA_INFO -> Triple(Icons.Outlined.MoreTime, Kit.Purple, "Extra time")
    AskKind.FORGOT -> Triple(Icons.Outlined.TimerOff, Kit.Danger, "Not clocked out")
    AskKind.NOT_IN -> Triple(Icons.Outlined.HourglassBottom, Kit.Amber, "Not clocked in")
    AskKind.SWAP -> Triple(Icons.Outlined.SwapHoriz, Kit.Purple, "Swap")
    AskKind.TAKE -> Triple(Icons.Outlined.PersonAddAlt, Kit.Purple, "Giving a shift")
    AskKind.OTHER_BRANCH -> Triple(Icons.Outlined.Storefront, Kit.Blue, "Not planned")
    AskKind.REFUSED -> Triple(Icons.Outlined.ErrorOutline, Kit.Danger, "Clock-in refused")
    AskKind.REMOVED -> Triple(Icons.Outlined.PersonOff, Kit.Grey, "Shifts emptied")
}

/** The button that opens the questions, with how many wait (Admin Hub → Shifts' title row). */
@Composable
internal fun ToAnswerButton(height: Dp = 38.dp, compact: Boolean = false) {
    if (!ShiftMock.on) return
    val count = ShiftMock.asks.size
    Surface(onClick = { ShiftMock.window = ShiftWindow.Answers }, modifier = Modifier.height(height), shape = RoundedCornerShape(8.dp), color = Color.White,
        border = BorderStroke(1.dp, if (count > 0) Kit.Blue.copy(alpha = 0.45f) else Kit.Border)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Outlined.Inbox, null, Modifier.size(17.dp), tint = if (count > 0) Kit.Blue else Kit.Ink)
            if (!compact) Text("To answer", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Ink, maxLines = 1)
            if (count > 0) Box(Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CircleShape).background(Kit.Blue).padding(horizontal = 5.dp), Alignment.Center) {
                Text("$count", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
            }
        }
    }
}

@Composable
internal fun AnswersWindow(me: CurrentUserResponse, onClose: () -> Unit) {
    val m = ShiftMock
    var group by remember { mutableStateOf(AskGroup.ALL) }
    val viewerRank = if (m.viewAsManager) ShiftVisibility.rankOf("MANAGER") else ShiftVisibility.rankOf(me.roles)
    val shown = m.asks.filter { it.kind in group.kinds }
    AppDialog("To answer", onClose, maxWidth = 760.dp, height = 780.dp,
        subtitle = if (m.asks.isEmpty()) "Nothing waits for you" else "${m.asks.size} waiting · Main Branch",
        buttons = { KitButton("Done", onClose, style = ButtonStyle.SECONDARY) }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AskGroup.entries.forEach { g ->
                val n = m.asks.count { it.kind in g.kinds }
                if (g != AskGroup.ALL && n == 0) return@forEach
                val on = g == group
                Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) Kit.GreenSoft else Color.White)
                    .border(1.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(50)).clickable { group = g }.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (on) Kit.Green else Kit.Ink)
                    Text("$n", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = if (on) Kit.Green else Kit.Muted)
                }
            }
        }
        if (m.viewAsManager) Notice(Icons.Outlined.Visibility, Kit.Grey, "Seen as a manager", line = "A manager's own early time is for an admin or the owner.")
        if (shown.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(Kit.GreenSoft), Alignment.Center) {
                    Icon(Icons.Outlined.TaskAlt, null, Modifier.size(32.dp), tint = Kit.Green)
                }
                Text("All answered", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Kit.Ink)
                Text("New questions come as notifications too.", fontFamily = Inter(), fontSize = 13.sp, color = Kit.Muted)
            }
        }
        shown.forEach { ask ->
            key(ask.id) { AskCard(ask, viewerRank, me) }
        }
    }
}

@Composable
private fun AskCard(ask: ManagerAsk, viewerRank: Int, me: CurrentUserResponse) {
    val m = ShiftMock
    val (icon, color, label) = ask.kind.look()
    val narrow = LocalNarrowDialog.current
    // Someone above the role answers; nobody answers their own.
    val locked = ask.kind in setOf(AskKind.EARLY, AskKind.EARLY_MANAGER, AskKind.EXTRA_ASK, AskKind.SWAP, AskKind.TAKE) &&
        !m.mayAnswer(viewerRank, ask.roleCode)
    var expanded by remember { mutableStateOf(false) }
    fun done(message: String, change: () -> Unit = {}) { change(); m.asks.remove(ask); m.say(message) }
    val first = ask.person.substringBefore(' ')
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(color))
            Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        ShiftAvatar(ask.person, 42.dp)
                        Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape).background(color), Alignment.Center) {
                            Icon(icon, null, Modifier.size(11.dp), tint = Color.White)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FactPill(label, color)
                            Text("${ask.role} · ${ask.time}", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Faint, maxLines = 1)
                        }
                        Text(ask.title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp, color = Kit.Ink)
                        Text(ask.line, fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 18.sp, color = Kit.Muted)
                    }
                }
                if (ask.kind == AskKind.REMOVED) {
                    Text(if (expanded) "Hide the days" else "See the 6 days", Modifier.padding(start = 54.dp).clip(RoundedCornerShape(6.dp)).clickable { expanded = !expanded }
                        .padding(horizontal = 4.dp, vertical = 2.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green)
                    AnimatedVisibility(expanded) {
                        FlowRow(Modifier.padding(start = 54.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Mon 18:00 – 23:00", "Tue 18:00 – 23:00", "Thu 12:00 – 18:00", "Fri 18:00 – 23:00", "Sat 12:00 – 18:00", "Sun 12:00 – 18:00")
                                .forEach { FactPill(it, Kit.Grey, Icons.Outlined.EventBusy) }
                        }
                    }
                }
                if (locked) {
                    Row(Modifier.padding(start = 54.dp).clip(RoundedCornerShape(8.dp)).background(Kit.Canvas).padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = Kit.Muted)
                        Text(if (ask.roleCode == "MANAGER") "An admin or the owner answers a manager's early time." else "Someone above ${ask.role.lowercase()}s answers this.",
                            fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
                    }
                } else {
                    FlowRow(Modifier.padding(start = if (narrow) 0.dp else 54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (ask.kind) {
                            AskKind.EARLY, AskKind.EARLY_MANAGER -> {
                                MiniButton("Count it", { done("Counted. The 40 min count with $first's hours.") {
                                    ask.shiftId?.let { id -> m.update(id) { it.copy(early = EarlyAnswer.COUNTED) } } } }, icon = Icons.Outlined.Check)
                                MiniButton("Don't count", { done("Not counted. $first's hours count from the shift's start.") {
                                    ask.shiftId?.let { id -> m.update(id) { it.copy(early = EarlyAnswer.NOT_COUNTED) } } } }, color = Kit.Ink, filled = false)
                            }
                            AskKind.EXTRA_ASK -> {
                                MiniButton("Allow", { done("$first works till 00:00.") }, icon = Icons.Outlined.Check)
                                MiniButton("No", { done("$first's hours count to 23:00.") }, color = Kit.Danger, filled = false)
                            }
                            AskKind.FORGOT -> {
                                MiniButton("Set the clock-out", { ask.shiftId?.let(m::item)?.let { m.over = ShiftWindow.Fix(it, forgot = true) } }, icon = Icons.Outlined.EditNote)
                                if (!m.mayFix(me.roles)) Text("Needs “Fix worked hours”", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Faint)
                            }
                            AskKind.SWAP, AskKind.TAKE -> {
                                MiniButton("Say yes", { done("Done. ${ask.person} and ${ask.other} were told.") {
                                    if (ask.kind == AskKind.SWAP) m.update("mock-a-sara-t3") { it.copy(swap = it.swap?.copy(step = SwapStep.APPROVED)) }
                                    else m.update("mock-a-klea-t5") { it.copy(swap = it.swap?.copy(step = SwapStep.APPROVED)) }
                                } }, icon = Icons.Outlined.Check)
                                MiniButton("Say no", { done("Said no. The shift stays $first's; both were told.") {
                                    if (ask.kind == AskKind.SWAP) m.update("mock-a-sara-t3") { it.copy(swap = it.swap?.copy(step = SwapStep.MANAGER_NO)) }
                                    else m.update("mock-a-klea-t5") { it.copy(swap = it.swap?.copy(step = SwapStep.MANAGER_NO)) }
                                } }, color = Kit.Danger, filled = false)
                            }
                            AskKind.NOT_IN -> MiniButton("Seen", { done("Seen.") }, color = Kit.Ink, filled = false, icon = Icons.Outlined.Check)
                            AskKind.REMOVED -> {
                                MiniButton("Plan someone else", { done("Open Admin Hub → Shifts → Plan shifts to fill them.") }, icon = Icons.Outlined.EventAvailable)
                                MiniButton("Seen", { done("Seen.") }, color = Kit.Ink, filled = false)
                            }
                            else -> MiniButton("Seen", { done("Seen.") }, color = Kit.Ink, filled = false, icon = Icons.Outlined.Check)
                        }
                    }
                }
            }
        }
    }
}
