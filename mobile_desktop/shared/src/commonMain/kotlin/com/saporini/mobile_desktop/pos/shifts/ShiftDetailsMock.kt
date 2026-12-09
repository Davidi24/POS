@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlin.time.Instant

// A shift's buttons under the new rules (MOCK while the screens are looked at, 2026-12-02): someone above the person fixes
// worked hours or marks a shift not worked (decision 9), counts early time (decision 4); the person asks someone to take or
// swap a coming shift, and takes the ask back (decision 6). Nobody fixes their own hours.
@Composable
internal fun MockShiftActions(item: ShiftItem, facts: ShiftFacts?, state: ShiftState, now: Instant, onDismiss: () -> Unit) {
    val m = ShiftMock
    val mine = item.userId == state.userId
    val start = (item.scheduledStart ?: item.startedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val coming = item.status == "SCHEDULED" && start != null && start > now
    val cancelled = item.status == "CANCELLED"
    val notWorked = facts?.notWorked == true
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.canManage && !mine && facts?.early == EarlyAnswer.WAITING) {
            KitButton("Count the early time", {
                m.update(item.id) { it.copy(early = EarlyAnswer.COUNTED) }
                m.asks.removeAll { it.shiftId == item.id }
                m.say("Counted: ${minutesText(facts.earlyMinutes)} more for ${item.userName.substringBefore(' ')}.")
            }, icon = Icons.Outlined.Check)
            KitButton("Don't count it", {
                m.update(item.id) { it.copy(early = EarlyAnswer.NOT_COUNTED) }
                m.asks.removeAll { it.shiftId == item.id }
                m.say("Not counted: the hours start at the shift's time.")
            }, style = ButtonStyle.SECONDARY)
        }
        if (state.canManage && !mine && !coming && !cancelled && !notWorked) {
            KitButton("Fix worked hours", { onDismiss(); m.open(ShiftWindow.Fix(item, forgot = facts?.forgotClockOut == true)) }, icon = Icons.Outlined.EditNote)
            KitButton("Mark as not worked", { onDismiss(); m.open(ShiftWindow.NotWorked(item)) }, style = ButtonStyle.DANGER_OUTLINE,
                icon = Icons.Outlined.EventBusy)
        }
        if (mine && coming) {
            val swap = facts?.swap
            val waiting = swap != null && (swap.step == SwapStep.ASKED || swap.step == SwapStep.OTHER_YES)
            if (waiting) {
                KitButton("Take back the ask", {
                    m.update(item.id) { it.copy(swap = null) }
                    m.say("Taken back. The shift stays yours.")
                }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Replay)
            } else if (swap?.step != SwapStep.APPROVED) {
                KitButton("Ask someone to take it", { onDismiss(); m.open(ShiftWindow.Swap(item, SwapKind.TAKE)) }, icon = Icons.Outlined.PersonAddAlt)
                KitButton("Swap it", { onDismiss(); m.open(ShiftWindow.Swap(item, SwapKind.SWAP)) }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.SwapHoriz)
            }
        }
    }
    if (mine && !coming && state.canManage && !cancelled) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.Tint).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = Kit.Muted)
            Text("Your own hours are fixed by someone above you.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        }
    }
}
