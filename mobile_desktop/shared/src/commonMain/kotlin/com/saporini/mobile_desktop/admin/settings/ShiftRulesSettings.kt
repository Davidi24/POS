package com.saporini.mobile_desktop.admin.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.AppDialog
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.SettingsCard
import com.saporini.mobile_desktop.core.components.SettingsRow
import com.saporini.mobile_desktop.core.components.SettingsSwitch
import com.saporini.mobile_desktop.core.components.TextInput
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.notifications.NotificationJump
import com.saporini.mobile_desktop.pos.shifts.BreakKind
import com.saporini.mobile_desktop.pos.shifts.ReminderTime
import com.saporini.mobile_desktop.pos.shifts.RoleRule
import com.saporini.mobile_desktop.pos.shifts.ShiftMock
import com.saporini.mobile_desktop.pos.shifts.ShiftRules
import com.saporini.mobile_desktop.pos.shifts.ShiftVisibility
import com.saporini.mobile_desktop.pos.shifts.minutesText
import kotlinx.coroutines.delay

// Admin Hub → Settings → Shifts, the parts the twelve decisions added (MOCK while the screens are looked at, 2026-12-02):
// clocking in from phones and the reminders, forgotten clock-outs, early and extra time per role (someone above the role
// decides), breaks (off by default), swaps and shift reminders. Every change saves on its own, like Devices & printing.

@Composable
internal fun ShiftRulesSettings(viewerRoles: List<String>, canEdit: Boolean, phone: Boolean) {
    val m = ShiftMock
    val rules = m.rules
    val onPin = m.actOnPin
    val editable = canEdit && !onPin
    var changes by remember { mutableIntStateOf(0) }
    LaunchedEffect(changes) {
        if (changes == 0) return@LaunchedEffect
        delay(700)
        m.say("Saved.")
    }
    fun change(next: ShiftRules) { m.rules = next; changes++ }
    val viewerRank = ShiftVisibility.rankOf(viewerRoles)

    if (onPin) PinNote()

    SettingsCard("Clocking in", note = "Staff clock in at the first thing they do in the POS or on the kitchen display.",
        icon = Icons.AutoMirrored.Outlined.Login) {
        SettingsRow("Phones can clock in", "Only on the restaurant's Wi-Fi. Off: tills, tablets and kitchen screens only.", divider = false) {
            SettingsSwitch(rules.phonesClockIn, { change(rules.copy(phonesClockIn = it)) }, enabled = editable)
        }
        SettingsRow("Remind someone who isn't clocked in", "While they work without being clocked in.") {
            Steps("every ${rules.remindEveryMinutes} min", editable,
                { change(rules.copy(remindEveryMinutes = (rules.remindEveryMinutes - 5).coerceAtLeast(5))) },
                { change(rules.copy(remindEveryMinutes = (rules.remindEveryMinutes + 5).coerceAtMost(60))) })
        }
        SettingsRow("Tell the managers someone isn't in", "After the shift has started.") {
            Steps("after ${rules.lateAfterMinutes} min", editable,
                { change(rules.copy(lateAfterMinutes = (rules.lateAfterMinutes - 5).coerceAtLeast(5))) },
                { change(rules.copy(lateAfterMinutes = (rules.lateAfterMinutes + 5).coerceAtMost(120))) })
        }
    }

    SettingsCard("Clocking out", note = "Someone who forgets is asked when they left; a manager sets the time.",
        icon = Icons.AutoMirrored.Outlined.Logout) {
        SettingsRow("Ask about a forgotten clock-out", "Counted from the end of the shift.", divider = false) {
            Steps("after ${minutesText(rules.forgotAfterMinutes)}", editable,
                { change(rules.copy(forgotAfterMinutes = (rules.forgotAfterMinutes - 10).coerceAtLeast(10))) },
                { change(rules.copy(forgotAfterMinutes = (rules.forgotAfterMinutes + 10).coerceAtMost(240))) })
        }
        SettingsRow("A shift that wasn't planned", "It has no end, so it's asked about after this long.") {
            Steps("after ${rules.forgotNoPlanHours} h", editable,
                { change(rules.copy(forgotNoPlanHours = (rules.forgotNoPlanHours - 1).coerceAtLeast(4))) },
                { change(rules.copy(forgotNoPlanHours = (rules.forgotNoPlanHours + 1).coerceAtMost(24))) })
        }
    }

    SettingsCard("Early and extra time", note = "Someone above a role decides for it: the owner for managers, a manager for waiters.",
        icon = Icons.Outlined.MoreTime) {
        SettingsRow("Coming a little early", "This early or less is never asked about: their time starts with the shift.", divider = false) {
            Steps("${rules.earlyGraceMinutes} min", editable,
                { change(rules.copy(earlyGraceMinutes = (rules.earlyGraceMinutes - 5).coerceAtLeast(0))) },
                { change(rules.copy(earlyGraceMinutes = (rules.earlyGraceMinutes + 5).coerceAtMost(30))) })
        }
        HorizontalDivider(color = Kit.RowBorder)
        RoleTable(rules.roles, viewerRank, editable, phone) { next -> change(rules.copy(roles = rules.roles.map { if (it.code == next.code) next else it })) }
        Text("Early time that isn't counted, and extra time that needs a yes but doesn't get one, are still worked: they're just not paid.",
            Modifier.padding(top = 8.dp), fontFamily = Inter(), fontSize = 11.5.sp, lineHeight = 16.sp, color = Kit.Muted)
    }

    BreaksCard(rules, editable) { change(it) }

    SettingsCard("Swaps", note = "Staff ask someone with the same role to take a shift or to swap one.", icon = Icons.Outlined.SwapHoriz) {
        SettingsRow("A manager says yes too", "After the other person. Off: the other person's yes is enough.", divider = false) {
            SettingsSwitch(rules.swapsNeedManager, { change(rules.copy(swapsNeedManager = it)) }, enabled = editable)
        }
    }

    SettingsCard("Shift reminders", note = "A new, moved or cancelled shift is always told at once.", icon = Icons.Outlined.NotificationsActive) {
        SettingsRow("Remind staff of their next shift", "Each person can switch reminders off in Profile → Notifications.", divider = false) {}
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderTime.entries.forEach { r ->
                Choice(r.label, rules.reminder == r, editable, Modifier.weight(1f)) { change(rules.copy(reminder = r)) }
            }
        }
    }

    SettingsCard("Who fixes worked hours", note = "Changing someone's clock-in or clock-out afterwards.", icon = Icons.Outlined.EditNote,
        iconTint = Kit.Blue) {
        InfoLine(Icons.Outlined.VerifiedUser, "The owner always can. Anyone else only when the owner gives them “Fix worked hours”.")
        InfoLine(Icons.Outlined.Block, "Nobody fixes their own hours, and it always needs the password.")
        InfoLine(Icons.Outlined.History, "The plan stays as it was. Each change keeps who, when and why, and the person sees it.")
        Row(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
            KitButton("Give it in Users", { NotificationJump.adminSection = "USERS" }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Group)
        }
    }

    SettingsCard("Who is put on shifts", note = "Only people who get paid. The owner decides that in Users → a role → Pay.",
        icon = Icons.Outlined.Payments, iconTint = Kit.Blue) {
        InfoLine(Icons.Outlined.Person, "An owner who works some days gets a working role too, like Waiter.")
        InfoLine(Icons.Outlined.VolunteerActivism, "Someone who helps for free gets pay 0: their hours are kept, nothing is paid.")
    }
}

@Composable
private fun PinNote() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.Amber.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = Kit.Amber)
        Text("You signed in with your PIN. Sign in with your password to change these.", Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.sp,
            color = Kit.Ink)
    }
}

/** Each paid role with its two switches; roles not below the person looking are locked. */
@Composable
private fun RoleTable(roles: List<RoleRule>, viewerRank: Int, editable: Boolean, phone: Boolean, onChange: (RoleRule) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        if (!phone) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ROLE", Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.5.sp, color = Kit.Muted)
            ColumnHead("COMING EARLY", "is counted only with a yes")
            ColumnHead("STAYING LONGER", "is counted only with a yes")
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp))) {
            roles.forEachIndexed { i, role ->
                val mine = viewerRank > role.rank
                val canChange = editable && mine
                if (i > 0) HorizontalDivider(color = Kit.RowBorder)
                if (phone) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoleName(role, mine)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Coming early needs a yes", Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Ink)
                            SettingsSwitch(role.earlyNeedsYes, { onChange(role.copy(earlyNeedsYes = it)) }, enabled = canChange)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Staying longer needs a yes", Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.sp, color = Kit.Ink)
                            SettingsSwitch(role.longerNeedsYes, { onChange(role.copy(longerNeedsYes = it)) }, enabled = canChange)
                        }
                    }
                } else Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { RoleName(role, mine) }
                    Box(Modifier.width(170.dp), Alignment.Center) { SettingsSwitch(role.earlyNeedsYes, { onChange(role.copy(earlyNeedsYes = it)) }, enabled = canChange) }
                    Box(Modifier.width(170.dp), Alignment.Center) { SettingsSwitch(role.longerNeedsYes, { onChange(role.copy(longerNeedsYes = it)) }, enabled = canChange) }
                }
            }
        }
    }
}

@Composable
private fun ColumnHead(title: String, line: String) {
    Column(Modifier.width(170.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.5.sp, color = Kit.Muted)
        Text(line, fontFamily = Inter(), fontSize = 10.5.sp, color = Kit.Faint, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RoleName(role: RoleRule, mine: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(role.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
        if (!mine) Row(Modifier.clip(RoundedCornerShape(50)).background(Kit.Tint).padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(11.dp), tint = Kit.Muted)
            Text("Someone above ${role.name} decides", fontFamily = Inter(), fontSize = 10.5.sp, color = Kit.Muted)
        }
    }
}

@Composable
private fun BreaksCard(rules: ShiftRules, editable: Boolean, onChange: (ShiftRules) -> Unit) {
    var editing by remember { mutableStateOf<BreakKind?>(null) }
    var adding by remember { mutableStateOf(false) }
    SettingsCard("Breaks", note = if (rules.breaksOn) "Staff tap Break in My shift and pick which one." else
        "Off: no Break button. Hours count from clock-in to clock-out.", icon = Icons.Outlined.Coffee,
        trailing = { SettingsSwitch(rules.breaksOn, { onChange(rules.copy(breaksOn = it)) }, enabled = editable) }) {
        if (!rules.breaksOn) return@SettingsCard
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp))) {
            rules.breakKinds.forEachIndexed { i, kind ->
                if (i > 0) HorizontalDivider(color = Kit.RowBorder)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background((if (kind.paid) Kit.Green else Kit.Amber).copy(alpha = 0.13f)), Alignment.Center) {
                        Icon(Icons.Outlined.Coffee, null, Modifier.size(16.dp), tint = if (kind.paid) Kit.Green else Kit.Amber)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(kind.name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
                        Text("${minutesText(kind.minutes)} · ${if (kind.paid) "paid" else "not paid"}", fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted)
                    }
                    if (editable) {
                        IconSquare(Icons.Outlined.Edit) { editing = kind }
                        if (rules.breakKinds.size > 1) IconSquare(Icons.Outlined.DeleteOutline, Kit.Danger) {
                            onChange(rules.copy(breakKinds = rules.breakKinds - kind))
                        }
                    }
                }
            }
        }
        if (editable) Row(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
            KitButton("Add a kind of break", { adding = true }, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Add)
        }
        Text("A break longer than its time is asked about, like a forgotten clock-out.", Modifier.padding(top = 4.dp), fontFamily = Inter(),
            fontSize = 11.5.sp, color = Kit.Muted)
    }
    val open = editing
    if (open != null || adding) BreakKindDialog(open, onClose = { editing = null; adding = false }) { saved ->
        onChange(rules.copy(breakKinds = if (open == null) rules.breakKinds + saved else rules.breakKinds.map { if (it.id == open.id) saved else it }))
        editing = null; adding = false
    }
}

@Composable
private fun BreakKindDialog(kind: BreakKind?, onClose: () -> Unit, onSave: (BreakKind) -> Unit) {
    var name by remember { mutableStateOf(kind?.name ?: "") }
    var minutes by remember { mutableIntStateOf(kind?.minutes ?: 15) }
    var paid by remember { mutableStateOf(kind?.paid ?: false) }
    AppDialog(if (kind == null) "Add a kind of break" else "Change the break", onClose, maxWidth = 460.dp, buttons = {
        KitButton("Cancel", onClose, style = ButtonStyle.SECONDARY)
        KitButton(if (kind == null) "Add" else "Save", {
            onSave(BreakKind(kind?.id ?: "b-${name.hashCode()}-$minutes", name.trim(), minutes, paid))
        }, enabled = name.isNotBlank() && (kind == null || kind.name != name.trim() || kind.minutes != minutes || kind.paid != paid))
    }) {
        TextInput(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = "Name", placeholder = "e.g. Lunch", required = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("How long", Modifier.weight(1f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
            Steps(minutesText(minutes), true, { minutes = (minutes - 5).coerceAtLeast(5) }, { minutes = (minutes + 5).coerceAtMost(120) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Paid", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Kit.Ink)
                Text("Off: the break's time is taken out of the hours.", fontFamily = Inter(), fontSize = 11.5.sp, color = Kit.Muted)
            }
            SettingsSwitch(paid, { paid = it })
        }
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.padding(top = 1.dp).size(16.dp), tint = Kit.Muted)
        Text(text, Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, color = Kit.Ink)
    }
}

@Composable
private fun Choice(text: String, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(38.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Kit.GreenSoft else Color.White)
        .border(if (on) 1.5.dp else 1.dp, if (on) Kit.Green else Kit.Border, RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick),
        Alignment.Center) {
        Text(text, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.sp, color = if (on) Kit.Green else Kit.Ink,
            maxLines = 1)
    }
}

@Composable
private fun IconSquare(icon: ImageVector, tint: Color = Kit.Ink, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Kit.Border, RoundedCornerShape(8.dp)).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = tint)
    }
}

/** − value + */
@Composable
private fun Steps(value: String, enabled: Boolean, onLess: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, Kit.Border, RoundedCornerShape(10.dp)), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(Kit.Tint).clickable(enabled = enabled, onClick = onLess), Alignment.Center) {
            Icon(Icons.Outlined.Remove, null, Modifier.size(18.dp), tint = if (enabled) Kit.Ink else Kit.Faint)
        }
        Text(value, Modifier.widthIn(min = 104.dp).padding(horizontal = 6.dp), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
            letterSpacing = 0.sp, color = Kit.Ink, textAlign = TextAlign.Center)
        Box(Modifier.size(36.dp).background(Kit.Tint).clickable(enabled = enabled, onClick = onMore), Alignment.Center) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = if (enabled) Kit.Ink else Kit.Faint)
        }
    }
}
