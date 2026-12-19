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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.SelectInput
import com.saporini.mobile_desktop.core.components.TextInput
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter

// Swapping a shift (decision 6; MOCK while the screens are looked at, 2026-12-02): "Take my shift" or "Swap with me", only
// people the shift is for (same role) who aren't working then; the other person says yes first, then a manager; nobody
// answering before the shift = it stays with the person who asked. Asking and saying yes work on a PIN.

private data class Colleague(val name: String, val busy: String? = null, val shifts: List<String> = emptyList())

private val Colleagues = listOf(
    Colleague("Dritan Gjoka", shifts = listOf("Saturday 12:00 – 18:00", "Sunday 18:00 – 23:00")),
    Colleague("Sara Basha", shifts = listOf("Friday 12:00 – 18:00", "Monday 18:00 – 23:00")),
    Colleague("Klea Dervishi", busy = "Works then: 18:00 – 23:00"),
    Colleague("Luan Berisha", busy = "At Blloku then: 17:00 – 23:00")
)

@Composable
internal fun SwapWindow(item: ShiftItem, startKind: SwapKind, onClose: () -> Unit) {
    val m = ShiftMock
    val zone = m.zone
    var kind by remember { mutableStateOf(startKind) }
    var who by remember { mutableStateOf<Colleague?>(null) }
    var theirs by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    val day = item.start.localDate(zone)
    val mine = "${day?.let { it.dayOfWeek.name.lowercase().replaceFirstChar { c -> c.uppercase() } } ?: ""} ${item.scheduledStart.clock(zone)} – ${item.scheduledEnd.clock(zone)}"
    val ready = who != null && (kind == SwapKind.TAKE || theirs != null)
    AppDialog(if (kind == SwapKind.TAKE) "Ask someone to take it" else "Swap with someone", onClose, maxWidth = 600.dp, subtitle = "Your shift: $mine", buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton("Send", {
            val other = who ?: return@KitButton
            m.update(item.id) { it.copy(swap = SwapAsk(kind, other.name, theirs, SwapStep.ASKED, note.trim().ifBlank { null })) }
            m.say("Asked. ${other.name.substringBefore(' ')} answers first, then a manager.")
            onClose()
        }, icon = Icons.Outlined.Send, enabled = ready)
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PickCard("Take my shift", "Someone works it instead of you", kind == SwapKind.TAKE, { kind = SwapKind.TAKE; theirs = null }, Modifier.weight(1f),
                icon = Icons.Outlined.PersonAddAlt)
            PickCard("Swap with me", "You take one of theirs", kind == SwapKind.SWAP, { kind = SwapKind.SWAP }, Modifier.weight(1f), icon = Icons.Outlined.SwapHoriz)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Who", Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                Text("Waiters only: the shift is for waiters", fontFamily = Inter(), fontSize = 11.sp, color = Kit.Faint)
            }
            Colleagues.forEach { c ->
                val busy = c.busy != null
                val picked = who == c
                Row(
                    Modifier.fillMaxWidth().alpha(if (busy) 0.55f else 1f).clip(RoundedCornerShape(10.dp)).background(if (picked) Kit.GreenSoft else Color.White)
                        .border(if (picked) 1.5.dp else 1.dp, if (picked) Kit.Green else Kit.Border, RoundedCornerShape(10.dp))
                        .clickable(enabled = !busy) { who = c; theirs = null }.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ShiftAvatar(c.name, 34.dp)
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                        Text(c.busy ?: "Free then", fontFamily = Inter(), fontSize = 11.5.sp, color = if (busy) Kit.Amber else Kit.Green)
                    }
                    if (busy) Icon(Icons.Outlined.EventBusy, null, Modifier.size(18.dp), tint = Kit.Faint)
                    else Box(Modifier.size(20.dp).clip(CircleShape).background(if (picked) Kit.Green else Color.White)
                        .border(1.5.dp, if (picked) Kit.Green else Kit.Border, CircleShape), Alignment.Center) {
                        if (picked) Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Color.White)
                    }
                }
            }
        }
        val person = who
        if (kind == SwapKind.SWAP && person != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Which of ${person.name.substringBefore(' ')}'s shifts do you take?", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Kit.Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    person.shifts.forEach { s ->
                        PickCard(s, null, theirs == s, { theirs = s }, Modifier.widthIn(min = 220.dp), icon = Icons.Outlined.Schedule)
                    }
                }
            }
        }
        TextInput(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = "A note", optional = true, placeholder = "e.g. Family dinner that evening")
        Notice(Icons.Outlined.Info, Kit.Blue, "${person?.name?.substringBefore(' ') ?: "The other person"} says yes first, then a manager",
            line = "Nobody answers before the shift starts: it stays yours. All of you are told at each step.")
    }
}

/** Which branches someone works at (decision 8): chosen by someone above them; never two places at once; one pay. */
@Composable
internal fun WorksAtWindow(onClose: () -> Unit) {
    val m = ShiftMock
    val people = m.staff.filterNot { it.name.contains("(removed)") }
    var person by remember { mutableStateOf(people.first()) }
    val branches = listOf("Main Branch" to "Rruga e Kavajës 12, Tirana", "Blloku" to "Rruga Pjetër Bogdani 7, Tirana", "Durrës" to "Lungomare, Durrës")
    val chosen = remember(person) { mutableStateListOf<String>().apply { add("Main Branch"); if (person.name.startsWith("Luan") || person.name.startsWith("Dritan")) add("Blloku") } }
    AppDialog("Where they work", onClose, maxWidth = 560.dp, subtitle = "Branches this person can be planned at", buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton("Save", { m.say("Saved. ${person.name.substringBefore(' ')} shows in those branches' planners."); onClose() }, icon = Icons.Outlined.Check,
            enabled = chosen.isNotEmpty())
    }) {
        SelectInput(person, people, { "${it.name} · ${it.roles.firstOrNull() ?: ""}" }, { person = it }, Modifier.fillMaxWidth(), label = "Who", icon = Icons.Outlined.Person)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            branches.forEach { (name, address) ->
                val on = name in chosen
                PickCard(name, address, on, { if (on) chosen.remove(name) else chosen.add(name) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Storefront)
            }
        }
        if (chosen.size > 1) Notice(Icons.Outlined.Block, Kit.Blue, "Never two places at once",
            line = "On Main 18:00 – 23:00 means ${chosen.drop(1).first()} can't plan them then. Each branch's planner shows when they're busy elsewhere.")
        Notice(Icons.Outlined.Payments, Kit.Green, "One pay", line = "Hours from every branch count together in Salary.")
        Text("Helping once somewhere else? If they may sign in on that branch's till, they can clock in there: it shows as not planned and its manager is told.",
            fontFamily = Inter(), fontSize = 12.sp, lineHeight = 17.sp, color = Kit.Muted)
    }
}
