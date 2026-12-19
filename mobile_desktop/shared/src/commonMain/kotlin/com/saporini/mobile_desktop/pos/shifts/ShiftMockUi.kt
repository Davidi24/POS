@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter

// The small pieces the step 7 screens share (MOCK data, screens first, 2026-12-02): a shift's fact pills, its hours by kind,
// its change history, a swap's steps, the tinted notices and the "Preview cases" button.

internal val NightBlue = Color(0xFF3F51B5)

/** A small rounded tag in a colour: "40 min late", "+1h 10m extra", "From Blloku". */
@Composable
internal fun FactPill(text: String, color: Color, icon: ImageVector? = null, strong: Boolean = false) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (strong) color else color.copy(alpha = 0.11f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        icon?.let { Icon(it, null, Modifier.size(11.dp), tint = if (strong) Color.White else color) }
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = if (strong) Color.White else color,
            maxLines = 1, softWrap = false)
    }
}

/** A made-up shift's facts. */
internal fun ShiftItem.facts(): ShiftFacts? = if (ShiftMock.on) ShiftMock.facts[id] else null

/** What a shift shows beyond its times, as pills (late, early, extra, not planned, another branch, past midnight...). */
internal fun factPillsOf(f: ShiftFacts, short: Boolean = false): List<Triple<String, Color, ImageVector>> = buildList {
    if (f.removed) add(Triple("Removed", Kit.Grey, Icons.Outlined.PersonOff))
    if (f.notWorked) add(Triple("Not worked", Kit.Danger, Icons.Outlined.EventBusy))
    if (f.forgotClockOut) add(Triple("Not clocked out", Kit.Danger, Icons.Outlined.TimerOff))
    if (f.notClockedIn) add(Triple("Not clocked in", Kit.Amber, Icons.Outlined.HourglassBottom))
    if (f.refused) add(Triple("Clock-in refused", Kit.Danger, Icons.Outlined.ErrorOutline))
    if (f.lateMinutes > 0) add(Triple("${minutesText(f.lateMinutes)} late", Kit.Amber, Icons.Outlined.HourglassBottom))
    if (f.earlyMinutes > 0) add(Triple(
        if (short) "${minutesText(f.earlyMinutes)} early" else "${minutesText(f.earlyMinutes)} early · ${f.early?.label ?: "not counted"}",
        when (f.early) { EarlyAnswer.COUNTED -> Kit.Green; EarlyAnswer.WAITING -> Kit.Blue; else -> Kit.Grey }, Icons.Outlined.Alarm))
    if (f.extraMinutes > 0) add(Triple(if (f.extraWaiting) "+${minutesText(f.extraMinutes)} · waiting" else "+${minutesText(f.extraMinutes)} extra",
        Kit.Purple, Icons.Outlined.MoreTime))
    if (f.notPlanned) add(Triple("Not planned", Kit.Amber, Icons.Outlined.EventBusy))
    f.branch?.let { add(Triple("From $it", Kit.Blue, Icons.Outlined.Storefront)) }
    f.endsNextDay?.let { add(Triple("Ends $it", NightBlue, Icons.Outlined.Bedtime)) }
    if (f.changes.isNotEmpty()) add(Triple("Fixed by ${f.changes.last().by}", Kit.Blue, Icons.Outlined.EditNote))
    if (f.paidMonth && !short) add(Triple("Month paid", Kit.Green, Icons.Outlined.Paid))
    f.swap?.let { add(Triple(swapLine(it, short = true), Kit.Purple, Icons.Outlined.SwapHoriz)) }
}

@Composable
internal fun FactPills(f: ShiftFacts, modifier: Modifier = Modifier, short: Boolean = false, limit: Int = 99) {
    val pills = factPillsOf(f, short)
    if (pills.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        pills.take(limit).forEach { (text, color, icon) -> FactPill(text, color, icon) }
        if (pills.size > limit) FactPill("+${pills.size - limit}", Kit.Grey)
    }
}

/** A tinted box that says something and may offer what to do about it. */
@Composable
internal fun Notice(
    icon: ImageVector, color: Color, title: String, modifier: Modifier = Modifier, line: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), Alignment.Center) {
                Icon(icon, null, Modifier.size(16.dp), tint = color)
            }
            Column(Modifier.weight(1f).padding(top = 1.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp, color = Kit.Ink)
                line?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, lineHeight = 17.sp, color = Kit.Muted) }
            }
        }
        actions?.let { Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = it) }
    }
}

/** A small button inside a notice or a card. */
@Composable
internal fun MiniButton(text: String, onClick: () -> Unit, color: Color = Kit.Green, filled: Boolean = true, icon: ImageVector? = null, enabled: Boolean = true) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(8.dp), color = if (filled) (if (enabled) color else Kit.Border) else Color.White,
        border = if (filled) null else BorderStroke(1.dp, color.copy(alpha = if (enabled) 0.45f else 0.2f)), modifier = Modifier.heightIn(min = 32.dp)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            icon?.let { Icon(it, null, Modifier.size(15.dp), tint = if (filled) Color.White else color) }
            Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (filled) Color.White else if (enabled) color else Kit.Faint,
                maxLines = 1)
        }
    }
}

/** The worked minutes split by kind (decision 7), for Salary to pay each kind as the owner sets (step 17). */
@Composable
internal fun HoursByKind(f: ShiftFacts, worked: Long) {
    val early = if (f.early == EarlyAnswer.COUNTED) f.earlyMinutes else 0
    val normal = if (f.normalMinutes > 0) f.normalMinutes.toLong() else (worked - f.nightMinutes - f.extraMinutes - early - f.holidayMinutes).coerceAtLeast(0)
    val kinds = listOf(
        Triple("Normal", normal, Kit.Green),
        Triple("Night (22:00 – 06:00)", f.nightMinutes.toLong(), NightBlue),
        Triple("Extra time", f.extraMinutes.toLong(), Kit.Purple),
        Triple("Early, counted", early.toLong(), Kit.Blue),
        Triple("Public holiday", f.holidayMinutes.toLong(), Kit.Amber)
    ).filter { it.second > 0 }
    if (kinds.isEmpty()) return
    val total = kinds.sumOf { it.second }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hours by kind", Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
            Text(hoursText(total), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
        }
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Kit.Tint)) {
            kinds.forEach { (_, minutes, color) -> Box(Modifier.weight(minutes.toFloat() / total).fillMaxHeight().background(color)) }
        }
        kinds.forEach { (name, minutes, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Text(name, Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Ink)
                Text(hoursText(minutes), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Ink)
            }
        }
        Text("Each kind is paid as set in Salary.", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Faint)
    }
}

/** Every change made to a shift's worked hours: what, old → new, who, when and why (decision 9). */
@Composable
internal fun ChangeHistory(changes: List<ShiftChange>, title: String? = "What was changed") {
    if (changes.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        title?.let { Text(it, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink) }
        changes.asReversed().forEachIndexed { index, change ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(Kit.Blue.copy(alpha = 0.12f)), Alignment.Center) {
                        Icon(if (change.what.startsWith("Marked")) Icons.Outlined.EventBusy else if (change.what.startsWith("Added")) Icons.Outlined.AddTask
                            else Icons.Outlined.EditNote, null, Modifier.size(15.dp), tint = Kit.Blue)
                    }
                    if (index < changes.size - 1) Box(Modifier.width(2.dp).weight(1f).background(Kit.Border))
                }
                Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(change.what, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(change.before, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Faint, textDecoration = TextDecoration.LineThrough, maxLines = 1)
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(13.dp), tint = Kit.Faint)
                        Text(change.after, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Kit.Ink, maxLines = 1)
                    }
                    Text("${change.by} · ${change.whenText}", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted)
                    Text("“${change.why}”", Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Kit.Canvas).padding(horizontal = 10.dp, vertical = 7.dp),
                        fontFamily = Inter(), fontSize = 12.sp, lineHeight = 17.sp, color = Kit.Ink)
                }
            }
        }
    }
}

/** "Dritan said yes", "Waiting for Sara"... */
internal fun swapLine(s: SwapAsk, short: Boolean = false): String {
    val first = s.other.substringBefore(' ')
    return when (s.step) {
        SwapStep.ASKED -> if (short) "Swap · asked $first" else "Waiting for $first to say yes"
        SwapStep.OTHER_YES -> if (short) "Swap · $first said yes" else "$first said yes. A manager answers next."
        SwapStep.APPROVED -> if (short) "Swapped with $first" else "Done: the manager said yes."
        SwapStep.OTHER_NO -> if (short) "Swap · $first said no" else "$first said no. The shift stays yours."
        SwapStep.MANAGER_NO -> if (short) "Swap · manager said no" else "The manager said no. The shift stays yours."
        SwapStep.NO_ANSWER -> if (short) "Swap · no answer" else "Nobody answered before the shift. It stays yours."
    }
}

/** A swap's three steps: asked → the other person → a manager (decision 6). */
@Composable
internal fun SwapSteps(s: SwapAsk, mine: Boolean) {
    val first = s.other.substringBefore(' ')
    val failed = s.step in setOf(SwapStep.OTHER_NO, SwapStep.MANAGER_NO, SwapStep.NO_ANSWER)
    // Each step: 2 = done, -1 = refused or no answer, 1 = waiting now, 0 = not yet.
    val other = when (s.step) { SwapStep.ASKED -> 1; SwapStep.OTHER_NO, SwapStep.NO_ANSWER -> -1; else -> 2 }
    val manager = when (s.step) { SwapStep.OTHER_YES -> 1; SwapStep.APPROVED -> 2; SwapStep.MANAGER_NO -> -1; else -> 0 }
    val steps = listOf(
        2 to (if (s.kind == SwapKind.TAKE) (if (mine) "You asked" else "Asked") else (if (mine) "You asked to swap" else "Asked to swap")),
        other to when (s.step) { SwapStep.OTHER_NO -> "$first said no"; SwapStep.NO_ANSWER -> "No answer"; SwapStep.ASKED -> "$first answers"; else -> "$first said yes" },
        manager to when (s.step) { SwapStep.MANAGER_NO -> "Manager said no"; SwapStep.APPROVED -> "Manager said yes"; else -> "A manager answers" }
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(18.dp), tint = Kit.Purple)
            Text(if (s.kind == SwapKind.TAKE) (if (s.incoming) "${s.other} asks you to take it" else "Given to ${s.other}")
                 else "Swap with ${s.other}${s.otherShift?.let { " · their $it" } ?: ""}",
                Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.Top) {
            steps.forEachIndexed { i, (state, label) ->
                val color = when (state) { 2 -> Kit.Green; -1 -> Kit.Danger; 1 -> Kit.Amber; else -> Kit.Border }
                val lineIn = if (i == 0) Color.Transparent else if (state == 2 || state == -1) color else Kit.Border
                val lineOut = if (i == steps.size - 1) Color.Transparent else if (steps[i + 1].first == 2 || steps[i + 1].first == -1) Kit.Green else Kit.Border
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(2.dp).background(lineIn))
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (state == 2 || state == -1) color else Color.White)
                            .border(1.5.dp, color, CircleShape), Alignment.Center) {
                            Icon(when (state) { 2 -> Icons.Outlined.Check; -1 -> Icons.Outlined.Close; 1 -> Icons.Outlined.HourglassTop; else -> Icons.Outlined.MoreHoriz },
                                null, Modifier.size(13.dp), tint = if (state == 2 || state == -1) Color.White else color.takeIf { state == 1 } ?: Kit.Faint)
                        }
                        Box(Modifier.weight(1f).height(2.dp).background(lineOut))
                    }
                    Text(label, fontFamily = Inter(), fontWeight = if (state != 0) FontWeight.SemiBold else FontWeight.Normal, fontSize = 11.sp,
                        color = when (state) { -1 -> Kit.Danger; 0 -> Kit.Muted; else -> Kit.Ink }, maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Text(swapLine(s), fontFamily = Inter(), fontSize = 12.sp, color = if (failed) Kit.Danger else Kit.Muted)
    }
}

/** The amber pill that opens every case of this step on screen (MOCK: only while the screens are looked at). */
@Composable
internal fun PreviewCasesButton(modifier: Modifier = Modifier, height: Dp = 38.dp, iconOnly: Boolean = false) {
    if (!ShiftMock.on) return
    Surface(onClick = { ShiftMock.window = ShiftWindow.Cases }, modifier = if (iconOnly) modifier.size(height) else modifier.height(height),
        shape = RoundedCornerShape(8.dp), color = Color(0xFFFFF6E6), border = BorderStroke(1.dp, Kit.Amber.copy(alpha = 0.5f))) {
        Row(if (iconOnly) Modifier.fillMaxSize() else Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
            Icon(Icons.Outlined.Science, if (iconOnly) "Preview cases" else null, Modifier.size(17.dp), tint = Kit.Amber)
            if (!iconOnly) Text("Preview cases", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Amber, maxLines = 1)
        }
    }
}

/** A person's face and name in a line, with a role under it. */
@Composable
internal fun PersonLine(name: String, line: String?, modifier: Modifier = Modifier, size: Dp = 36.dp, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ShiftAvatar(name, size)
        Column(Modifier.weight(1f)) {
            Text(name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Kit.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            line?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing?.invoke()
    }
}

/** A choice drawn as a framed card with a tick (one of a few). */
@Composable
internal fun PickCard(title: String, line: String?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null,
                      enabled: Boolean = true) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (selected) Kit.GreenSoft else Color.White)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Kit.Green else Kit.Border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon?.let {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) Kit.Green.copy(alpha = 0.14f) else Kit.Tint), Alignment.Center) {
                Icon(it, null, Modifier.size(17.dp), tint = if (!enabled) Kit.Faint else if (selected) Kit.Green else Kit.Ink)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (enabled) Kit.Ink else Kit.Faint, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            line?.let { Text(it, fontFamily = Inter(), fontSize = 11.5.sp, lineHeight = 15.sp, color = if (enabled) Kit.Muted else Kit.Faint, maxLines = 2) }
        }
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (selected) Kit.Green else Color.White).border(1.5.dp, if (selected) Kit.Green else Kit.Border, CircleShape),
            Alignment.Center) {
            if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White)
        }
    }
}
