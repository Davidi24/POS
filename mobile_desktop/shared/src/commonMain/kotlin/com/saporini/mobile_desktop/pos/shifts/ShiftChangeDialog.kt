package com.saporini.mobile_desktop.pos.shifts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.FieldBlock
import com.saporini.mobile_desktop.core.components.FieldPair
import com.saporini.mobile_desktop.core.components.FormColors
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.ScrollColumn
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.datetime.*
import kotlin.time.Instant

// Change this shift (user, 2026-12-03: "I can change a specific shift if I want and apply to all users"): a shift on one day, from
// its card on the week, gets new hours for everyone on it at once (tonight's Evening ends at 22:00). Everyone is ticked; a tick
// taken off leaves that person as they were. Someone already in keeps their start and gets the new end; who finished keeps theirs.
// Only that day: the usual shift itself is changed in Plan shifts.

/** A shift on one day as its card shows it: [items] are the people on it. */
internal class CrewEdit(val day: LocalDate, val title: String, val start: LocalTime, val end: LocalTime, val items: List<ShiftItem>)

private val Changeable = setOf(ShiftLook.PLANNED, ShiftLook.LATE, ShiftLook.ON_DUTY, ShiftLook.ON_BREAK)

/** The people a change of hours reaches: planned, not in yet, or on now. Who worked it, missed it or was taken off keeps theirs. */
internal fun changeableOn(items: List<ShiftItem>, now: Instant): List<ShiftItem> =
    items.filter { it.status != "CANCELLED" && lookOf(it, now) in Changeable }

/**
 * [item]'s new start and end when its shift on [day] runs [start]–[end]. Someone already in keeps the start they had; an end at or
 * before the start is the next day.
 */
internal fun retimed(item: ShiftItem, day: LocalDate, start: LocalTime, end: LocalTime, zone: TimeZone): Pair<String, String> {
    val startAt = if (item.startedAt != null || item.active) item.scheduledStart ?: item.startedAt ?: LocalDateTime(day, start).toInstant(zone).toString()
        else LocalDateTime(day, start).toInstant(zone).toString()
    val endDay = if (end <= start) day.plus(DatePeriod(days = 1)) else day
    return startAt to LocalDateTime(endDay, end).toInstant(zone).toString()
}

/**
 * New hours for a shift on one day. Starts and Ends (the start is locked once the shift has begun), then everyone it changes,
 * ticked, with Select all. Save sends the ticked people and the new hours.
 */
@Composable
internal fun ChangeShiftDialog(
    edit: CrewEdit, zone: TimeZone, now: Instant, roleOf: Map<String, String>, onDismiss: () -> Unit,
    onSave: (List<ShiftItem>, LocalTime, LocalTime) -> Unit
) {
    val people = remember(edit) { changeableOn(edit.items, now) }
    val finished = edit.items.count { it.status != "CANCELLED" } - people.size
    var start by remember(edit) { mutableStateOf(edit.start) }
    var end by remember(edit) { mutableStateOf(edit.end) }
    var chosen by remember(edit) { mutableStateOf(people.mapTo(HashSet()) { it.id }.toSet()) }
    val started = LocalDateTime(edit.day, edit.start).toInstant(zone) <= now
    val endAt = LocalDateTime(if (end <= start) edit.day.plus(DatePeriod(days = 1)) else edit.day, end).toInstant(zone)
    val nowTime = now.toLocalDateTime(zone).time
    val problem = when {
        start == end -> "It can't start and end at the same time."
        started && endAt <= now -> "Pick an end after now (${nowTime.hhmm()})."
        else -> null
    }
    val changed = start != edit.start || end != edit.end
    val picked = people.filter { it.id in chosen }
    val label = when (picked.size) {
        0 -> "Pick someone"
        1 -> "Change ${picked.first().userName.substringBefore(' ')}'s hours"
        else -> "Change for ${picked.size} people"
    }
    AppDialog(
        "Change this shift", onDismiss, maxWidth = 520.dp,
        subtitle = "${edit.title} · ${edit.day.weekdayShort()} ${edit.day.shortDay()} · ${edit.start.hhmm()} – ${edit.end.hhmm()}",
        buttons = {
            KitButton("Cancel", onDismiss, style = ButtonStyle.SECONDARY)
            KitButton(label, { onSave(picked, start, end) }, enabled = changed && problem == null && picked.isNotEmpty())
        }
    ) {
        FieldPair(
            { m -> if (started) LockedTime("Starts", edit.start, m) else ShiftTimeField("Starts", start, m) { start = it } },
            { m -> ShiftTimeField("Ends", end, m, hint = if (end <= start) "The next day" else null) { end = it } }
        )
        when {
            problem != null -> Text(problem, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Kit.Danger)
            started -> Text("It has started, so only the end can change.", fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Who it changes", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
            Text("${chosen.size} of ${people.size}", Modifier.padding(start = 8.dp).weight(1f), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
            val all = chosen.size == people.size
            Text(if (all) "Unselect all" else "Select all",
                Modifier.clip(RoundedCornerShape(6.dp)).clickable { chosen = if (all) emptySet() else people.mapTo(HashSet()) { it.id } }
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Kit.Green)
        }
        // One quiet checklist: a tick, the face, name and role; someone left out fades.
        val shape = RoundedCornerShape(10.dp)
        ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(shape).border(1.dp, Kit.Border, shape)) {
            people.forEachIndexed { i, item ->
                val on = item.id in chosen
                if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 44.dp).height(1.dp).background(Kit.Border))
                Row(
                    Modifier.fillMaxWidth().clickable { chosen = if (on) chosen - item.id else chosen + item.id }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(if (on) Kit.Green else Color.White)
                        .border(1.5.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(5.dp)), Alignment.Center) {
                        if (on) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White)
                    }
                    Box(Modifier.alpha(if (on) 1f else 0.5f)) { ShiftAvatar(item.userName, 28.dp) }
                    Column(Modifier.weight(1f)) {
                        Text(item.userName, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 13.sp, color = if (on) Kit.Ink else Kit.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(roleOf[item.userId] ?: "Team", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (finished > 0) Text(if (finished == 1) "1 person already finished: their hours stay." else "$finished people already finished: their hours stay.",
            fontFamily = Inter(), fontSize = 12.sp, color = Kit.Muted)
    }
}

/** A time that can't change any more (the shift has begun). */
@Composable
private fun LockedTime(label: String, value: LocalTime, modifier: Modifier) {
    FieldBlock(label, modifier) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF4F4F5))
                .border(1.dp, FormColors.Border, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = Kit.Muted)
            Text(value.hhmm(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Kit.Muted, maxLines = 1)
        }
    }
}
