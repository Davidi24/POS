@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saporini.mobile_desktop.admin.devices.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.admin.devices.DeviceDto
import com.saporini.mobile_desktop.admin.devices.DevicesScreenModel
import com.saporini.mobile_desktop.admin.devices.DevicesState
import com.saporini.mobile_desktop.core.components.ButtonStyle
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitButton
import com.saporini.mobile_desktop.core.components.RowAction
import com.saporini.mobile_desktop.core.components.RowActionsMenu
import com.saporini.mobile_desktop.core.components.ScrollColumn
import com.saporini.mobile_desktop.core.format.agoText
import com.saporini.mobile_desktop.core.format.dateTimeText
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.session.TillHeartbeat
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.core.ui.ScreenSize
import com.saporini.mobile_desktop.pos.reservations.ui.RestaurantTime
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Clock
import mobile_desktop.shared.generated.resources.Res
import mobile_desktop.shared.generated.resources.inventory_stock_items
import mobile_desktop.shared.generated.resources.shifts_needs_review
import mobile_desktop.shared.generated.resources.supplier_place

// One device on a page of its own (redone 2026-11-25, user: "the design of this page is terrible; use icons, make it
// professional"). A header with the picture, the name, how it is and its key facts in one strip (last seen, connected,
// branch, who signs in), then cards that all look alike: an icon tile in the card's colour, a title and one line, and their
// content: connecting it (this device; a code), its state as one row of choices, who can sign in, how it's reached and its
// details as icon lines. Two columns on a computer, one on phones.

private val PhotoBand = Color(0xFF0B0C0B)

/** How each state looks: its word, what it means, its icon and colour. */
internal data class StateLook(val label: String, val line: String, val icon: ImageVector, val color: Color)

internal fun stateLook(status: String?): StateLook = when (status) {
    "ACTIVE" -> StateLook("In use", "Works normally", Icons.Outlined.CheckCircle, Kit.Blue)
    "MAINTENANCE" -> StateLook("In repair", "Kept, but not used for now", Icons.Outlined.Build, Kit.Purple)
    "INACTIVE" -> StateLook("Switched off", "Can't be used until switched on", Icons.Outlined.PowerSettingsNew, Kit.Grey)
    "BLOCKED" -> StateLook("Blocked", "Lost or stolen: locked out", Icons.Outlined.Block, Kit.Danger)
    "RETIRED" -> StateLook("Retired", "No longer used", Icons.Outlined.Inventory2, Kit.Grey)
    else -> StateLook("To confirm", "Added, not confirmed yet", Icons.Outlined.HourglassTop, Kit.Amber)
}

private val StateOrder = listOf("ACTIVE", "MAINTENANCE", "INACTIVE", "BLOCKED", "RETIRED")

/**
 * Why a card terminal or a cash drawer can't be in use yet, or null (user, 2026-11-28: "how can it be in use when it's not
 * connected; in use means everything has passed, so it's ready").
 */
internal fun notReadyReason(device: DeviceDto): String? = when {
    device.linkedDeviceId != null -> null
    device.deviceType == "PAYMENT_TERMINAL" -> "Connect it to a till or tablet first"
    device.deviceType == "CASH_DRAWER" -> "Plug it into a printer first"
    else -> null
}

/** The state a device shows: a card terminal or drawer that isn't connected reads so, never In use or To confirm. */
internal fun shownLook(device: DeviceDto): StateLook {
    val reason = notReadyReason(device)
    if (reason == null || (device.status != "ACTIVE" && device.status != "PROVISIONING")) return stateLook(device.status)
    return StateLook(if (device.deviceType == "CASH_DRAWER") "Not plugged in yet" else "Not connected yet", reason, Icons.Outlined.LinkOff, Kit.Amber)
}

/** "Are you sure?" before a state changes (user, 2026-11-28): the question and its line for each state. */
private fun stateQuestion(status: String, name: String): Pair<String, String> = when (status) {
    "ACTIVE" -> "Put $name in use?" to "It works normally."
    "MAINTENANCE" -> "Put $name in repair?" to "It's kept, but not used for now."
    "INACTIVE" -> "Switch $name off?" to "It can't be used until it's switched on again."
    "BLOCKED" -> "Block $name?" to "For a lost or stolen device: it's locked out."
    "RETIRED" -> "Retire $name?" to "It's no longer used."
    else -> "Change $name?" to ""
}

@Composable
internal fun DevicePage(
    modifier: Modifier, device: DeviceDto, state: DevicesState, model: DevicesScreenModel, size: ScreenSize,
    onBack: () -> Unit, onConfirm: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit
) {
    val kind = kindOf(device)
    val wide = size.isDesktop
    var moving by remember { mutableStateOf(false) }
    // Setting up a device (a code shown, someone typing it) takes a while: a till waits 3 minutes here before it locks
    // (user, 2026-11-25: "when I'm in that part don't make me sleep, make it stay 3 or 4 minutes").
    com.saporini.mobile_desktop.core.session.IdleTime(com.saporini.mobile_desktop.core.session.IdleLevel.IMPORTANT)
    ScrollColumn(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DeviceHeader(device, kind, state, size, onConfirm, onEdit, onRemove, onMove = { moving = true })
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { LeftCards(device, kind, state, model, onEdit) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { RightCards(device, kind, state, model, onEdit) }
            }
        } else {
            LeftCards(device, kind, state, model, onEdit)
            RightCards(device, kind, state, model, onEdit)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (moving) MoveBranchDialog(device, state, model) { moving = false }
}

// ---------- The header ----------

/**
 * The device at the top: its picture whole on the black band; its name ("This device" on the one you're on), kind, code and
 * maker; how it is in one pill; Confirm / Edit / ⋮; and its key facts in one strip.
 */
@Composable
private fun DeviceHeader(
    device: DeviceDto, kind: DeviceKind, state: DevicesState, size: ScreenSize,
    onConfirm: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit, onMove: () -> Unit
) {
    val here = hereId() == device.id
    val heartbeat by TillHeartbeat.state.collectAsState()
    val link = if (kind.pairs) linkOf(device, here, heartbeat) else null
    val phone = size.isPhone
    val facts = headerFacts(device, kind, state, link, here, onMove)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Color.White,
        border = BorderStroke(if (here) 1.5.dp else 1.dp, if (here) Kit.Ink.copy(alpha = 0.45f) else Kit.Border), shadowElevation = 2.dp) {
        val picture: @Composable (Modifier) -> Unit = { m ->
            Box(m.background(PhotoBand)) {
                Image(painterResource(kind.image), kind.title, Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
                if (link != null) LinkDot(link, 18.dp, Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
        }
        val body: @Composable (Modifier) -> Unit = { m ->
            Column(m.padding(horizontal = if (phone) 16.dp else 24.dp, vertical = if (phone) 16.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            Text(device.name, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = if (phone) 21.sp else 25.sp,
                                letterSpacing = (-0.3).sp, color = Kit.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (here) HereBadge()
                        }
                        Text(listOfNotNull(deviceTypeLabel(device.deviceType), device.code,
                            listOfNotNull(device.manufacturer, device.model).joinToString(" ").ifBlank { null }).joinToString("  ·  "),
                            fontFamily = Inter(), fontSize = 13.sp, letterSpacing = 0.sp, color = Kit.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (state.canEdit) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (device.status == "PROVISIONING" && !kind.pairs && notReadyReason(device) == null && !phone)
                            KitButton("Confirm it works", onConfirm, icon = Icons.Outlined.Verified, enabled = !state.saving)
                        if (!phone) KitButton("Edit", onEdit, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Edit, enabled = !state.saving)
                        RowActionsMenu(listOfNotNull(
                            RowAction("Confirm it works", Icons.Outlined.Verified, onClick = onConfirm)
                                .takeIf { device.status == "PROVISIONING" && !kind.pairs && notReadyReason(device) == null && phone },
                            RowAction("Edit", Icons.Outlined.Edit, onClick = onEdit).takeIf { phone },
                            RowAction("Remove", Icons.Outlined.DeleteOutline, danger = true, onClick = onRemove)
                        ), busy = state.saving)
                    }
                }
                // How it is, in one line.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (link != null) {
                        LinkPill(link, big = true)
                        Text(linkDetail(device, link, here), fontFamily = Inter(), fontSize = 13.sp, letterSpacing = 0.sp, color = Kit.Muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    } else if (kind == DeviceKind.PRINTER && reachOf(device) != null) {
                        // Whether it answers, as tills found it (user, 2026-11-27).
                        val reach = reachOf(device)!!
                        StatePillBig(StateLook(reach.label, "", reach.icon, reach.color))
                        Text(reachDetail(device, reach), fontFamily = Inter(), fontSize = 13.sp, letterSpacing = 0.sp,
                            color = if (reach == Reach.OFFLINE) Kit.Danger else Kit.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else {
                        StatePillBig(shownLook(device))
                        if (kind == DeviceKind.PRINTER) Text(connectionLabel(device.printerConnectionType), fontFamily = Inter(), fontSize = 13.sp,
                            letterSpacing = 0.sp, color = Kit.Muted)
                    }
                }
                FactStrip(facts, phone)
            }
        }
        if (phone) Column {
            picture(Modifier.fillMaxWidth().height(150.dp))
            body(Modifier.fillMaxWidth())
        } else Row(Modifier.height(IntrinsicSize.Min)) {
            picture(Modifier.width(if (size.isDesktop) 270.dp else 220.dp).fillMaxHeight().heightIn(min = 210.dp))
            body(Modifier.weight(1f))
        }
    }
}

/** A device's state as a pill with its icon, for devices that don't sign in. */
@Composable
private fun StatePillBig(look: StateLook) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(look.color.copy(alpha = 0.12f)).padding(start = 9.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(look.icon, null, Modifier.size(15.dp), tint = look.color)
        Text(look.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.sp, color = look.color)
    }
}

/** One fact in the header's strip: an icon, a small label, the value, and maybe a link ("Change"). */
private class Fact(val icon: ImageVector, val label: String, val value: String, val valueColor: Color = Kit.Ink,
                   val action: String? = null, val onAction: (() -> Unit)? = null)

private fun headerFacts(device: DeviceDto, kind: DeviceKind, state: DevicesState, link: Link?, here: Boolean, onMove: () -> Unit): List<Fact> {
    val now = Clock.System.now()
    val zone = RestaurantTime.zone
    val branch = state.branchChoices.firstOrNull { it.id == state.branchId }
    // The branch only when the restaurant has several (user, 2026-11-25: "with one branch no need").
    val branchFact = if (state.branchChoices.size > 1 && kind != DeviceKind.PRINTER)
        Fact(Icons.Outlined.Storefront, "Branch", branch?.name ?: "This branch",
            action = if (state.canEdit) "Change" else null, onAction = if (state.canEdit) onMove else null) else null
    return when {
        link != null -> listOfNotNull(
            Fact(Icons.Outlined.Schedule, "Last seen", if (link == Link.ONLINE) "Now" else device.lastSeenAt?.let { agoText(it, now, zone) } ?: "Never",
                if (link == Link.ONLINE) OnlineGreen else Kit.Ink),
            Fact(Icons.Outlined.Link, "Connected", device.connectedAt?.let { agoText(it, now, zone) } ?: "Not yet",
                if (device.connected || here) Kit.Ink else Kit.Amber),
            branchFact,
            if (kind == DeviceKind.TILL || kind == DeviceKind.TABLET) Fact(Icons.Outlined.Groups, "Who signs in", state.signIn?.let { view ->
                when {
                    view.everyone -> "Everyone"
                    view.roles.isNotEmpty() && view.people.isEmpty() -> view.roles.joinToString(", ") { it.name }
                    else -> listOfNotNull(view.roles.size.takeIf { it > 0 }?.let { if (it == 1) "1 role" else "$it roles" },
                        view.people.size.takeIf { it > 0 }?.let { if (it == 1) "1 person" else "$it people" }).joinToString(" · ")
                }
            } ?: "–") else null
        )
        kind == DeviceKind.PRINTER -> listOf(
            Fact(Icons.Outlined.Cable, "Connection", connectionLabel(device.printerConnectionType)),
            Fact(Icons.Outlined.Lan, "Address", listOfNotNull(device.printerIp, device.printerPort?.toString()).joinToString(":").ifBlank { "–" }),
            Fact(Icons.Outlined.Receipt, "Paper", "${device.paperWidthMm ?: "–"} mm")
        )
        // What a card terminal or drawer is connected to, never "Plugged in" when it isn't (2026-11-28).
        kind == DeviceKind.CARD -> listOfNotNull(Fact(Icons.Outlined.PointOfSale, "Connected to",
            device.linkedDeviceName?.let { "$it · ${if (device.linkType == "USB") "Cable" else "Bluetooth"}" } ?: "Not connected yet",
            if (device.linkedDeviceId == null) Kit.Amber else Kit.Ink), branchFact)
        kind == DeviceKind.DRAWER -> listOfNotNull(Fact(Icons.Outlined.Print, "Plugged into", device.linkedDeviceName ?: "Not plugged in yet",
            if (device.linkedDeviceId == null) Kit.Amber else Kit.Ink), branchFact)
        else -> listOfNotNull(Fact(Icons.Outlined.Cable, "Connection", if (device.status == "ACTIVE") "Plugged in" else "Not checked yet"), branchFact)
    }
}

/** The facts side by side on a soft strip, divided by thin lines; two a row on phones. */
@Composable
private fun FactStrip(facts: List<Fact>, phone: Boolean) {
    if (facts.isEmpty()) return
    val perRow = if (phone) 2 else facts.size
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Kit.Canvas).border(1.dp, Kit.RowBorder, RoundedCornerShape(14.dp))) {
        facts.chunked(perRow).forEachIndexed { r, row ->
            if (r > 0) HorizontalDivider(color = Kit.RowBorder)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                row.forEachIndexed { i, fact ->
                    if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Kit.RowBorder))
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(fact.icon, null, Modifier.size(14.dp), tint = Kit.Faint)
                            Text(fact.label.uppercase(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, letterSpacing = 0.6.sp,
                                color = Kit.Faint, maxLines = 1)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(fact.value, Modifier.weight(1f, fill = false), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.5.sp,
                                letterSpacing = 0.sp, color = fact.valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val act = fact.onAction
                            if (fact.action != null && act != null) Text(fact.action, Modifier.clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = act).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 4.dp, vertical = 1.dp),
                                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, letterSpacing = 0.sp, color = Kit.Blue)
                        }
                    }
                }
                repeat(perRow - row.size) { Box(Modifier.width(1.dp).fillMaxHeight().background(Kit.RowBorder)); Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- The cards ----------

@Composable
private fun LeftCards(device: DeviceDto, kind: DeviceKind, state: DevicesState, model: DevicesScreenModel, onEdit: () -> Unit) {
    // Connecting it, in one card (user, 2026-11-27): Use this device, or a code typed on another device in Devices → Enter a
    // code (a card terminal on its own pairing screen); Disconnect while it's in use.
    if (kind == DeviceKind.TILL || kind == DeviceKind.TABLET) ConnectCard(device, state, model)
    // A card terminal works through the till or tablet it's connected to; a drawer through its printer (2026-11-27).
    if (kind == DeviceKind.CARD) TerminalLinkCard(device, state, model)
    if (kind == DeviceKind.DRAWER) DrawerCard(device, state, model)
    // Who can sign in with their PIN (tills, tablets and screens), then its state: using it on the left, what's known about it
    // on the right, so the two columns come out about as long (user, 2026-11-27: "put the cards in a better order").
    if (kind == DeviceKind.TILL || kind == DeviceKind.TABLET) SignInCard(device, state, model)
    if (kind == DeviceKind.TILL || kind == DeviceKind.TABLET) FloorCard(device, state, model)
    // A printer: the tills and kitchen stations it prints for, and a real test page (2026-11-27).
    if (kind == DeviceKind.PRINTER) PrinterJobsCard(device, state, model)
    StateCard(device, kind, state, model)
}

@Composable
private fun RightCards(device: DeviceDto, kind: DeviceKind, state: DevicesState, model: DevicesScreenModel, onEdit: () -> Unit) {
    ReachCard(device, kind, state.devices.firstOrNull { it.id == device.hostDeviceId }?.name,
        onChange = if (kind == DeviceKind.PRINTER && state.canEdit) ({ model.editConnection(device.id) }) else null)
    DetailsCard(device, state, onEdit)
}

/**
 * A card on a device's page: an icon tile in [tint], the title and one line, maybe something at the right ([trailing]),
 * then its content.
 */
@Composable
internal fun Panel(
    title: String, subtitle: String?, icon: ImageVector, tint: Color, modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    // One of the app's 3D pictures instead of the icon (user, 2026-11-25: "use the 3D icons I generated").
    picture: org.jetbrains.compose.resources.DrawableResource? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Kit.Border), shadowElevation = 1.dp) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (picture != null) Box(Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).background(Kit.Canvas)
                    .border(1.dp, Kit.RowBorder, RoundedCornerShape(13.dp)), Alignment.Center) {
                    Image(painterResource(picture), null, Modifier.fillMaxSize().padding(5.dp), contentScale = ContentScale.Fit)
                } else Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)), Alignment.Center) {
                    Icon(icon, null, Modifier.size(21.dp), tint = tint)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.5.sp, letterSpacing = (-0.1).sp, color = Kit.Ink)
                    subtitle?.let { Text(it, fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = Kit.Muted) }
                }
                trailing?.let { Spacer(Modifier.width(10.dp)); it() }
            }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

/** One line of facts in a card: an icon, the label, and the value at the right. */
internal class InfoLine(val icon: ImageVector, val label: String, val value: String, val valueColor: Color = Kit.Ink)

@Composable
internal fun InfoLines(lines: List<InfoLine>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, Kit.RowBorder, RoundedCornerShape(12.dp))) {
        lines.forEachIndexed { i, line ->
            if (i > 0) HorizontalDivider(color = Kit.RowBorder)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(line.icon, null, Modifier.size(17.dp), tint = Kit.Muted)
                Text(line.label, Modifier.weight(1f), fontFamily = Inter(), fontSize = 13.sp, letterSpacing = 0.sp, color = Kit.Muted, maxLines = 1)
                Text(line.value, Modifier.weight(1.4f), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, letterSpacing = 0.sp,
                    color = line.valueColor, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The device's state as one row of choices (in use, in repair, switched off, blocked, retired), what the chosen one means under it. */
@Composable
private fun StateCard(device: DeviceDto, kind: DeviceKind, state: DevicesState, model: DevicesScreenModel) {
    val current = shownLook(device)
    val notReady = notReadyReason(device)
    // A state changes only after "Are you sure?" (user, 2026-11-28).
    var asking by remember(device.id) { mutableStateOf<String?>(null) }
    asking?.let { status ->
        val (title, line) = stateQuestion(status, device.name)
        com.saporini.mobile_desktop.core.components.ConfirmDialog(title, line, "Yes, change it", onConfirm = {
            asking = null
            when {
                kind == DeviceKind.PRINTER -> model.setPrinterStatus(device.id, status)
                else -> model.setStatus(device.id, status)
            }
        }, onDismiss = { asking = null }, danger = status == "BLOCKED" || status == "RETIRED", busy = state.saving)
    }
    Panel("State", null, Icons.Outlined.ToggleOn, current.color,
        picture = Res.drawable.shifts_needs_review) {
        if (notReady != null && (device.status == "ACTIVE" || device.status == "PROVISIONING")) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFF8EC))
                .border(1.dp, Color(0xFFF1DDB5), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.LinkOff, null, Modifier.size(18.dp), tint = Kit.Amber)
                Text("$notReady. It can be in use once it is.", fontFamily = Inter(), fontSize = 12.5.sp, letterSpacing = 0.sp, color = Kit.Ink)
            }
        } else if (device.status == "PROVISIONING") {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFF8EC))
                .border(1.dp, Color(0xFFF1DDB5), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.HourglassTop, null, Modifier.size(18.dp), tint = Kit.Amber)
                Text(if (kind.pairs) "Not confirmed yet. Connecting it puts it in use." else "Not confirmed yet. Check it works, then confirm it.",
                    fontFamily = Inter(), fontSize = 12.5.sp, letterSpacing = 0.sp, color = Kit.Ink)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StateOrder.forEach { status ->
                val look = stateLook(status)
                // Not connected: never shown as In use, and it can't be put in use.
                val chosen = device.status == status && !(status == "ACTIVE" && notReady != null)
                val blocked = status == "ACTIVE" && notReady != null
                val enabled = state.canEdit && !state.saving && !chosen && !blocked
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(if (chosen) look.color.copy(alpha = 0.10f) else Color.White)
                    .border(if (chosen) 1.5.dp else 1.dp, if (chosen) look.color.copy(alpha = 0.6f) else Kit.Border, RoundedCornerShape(10.dp))
                    .then(if (enabled) Modifier.clickable { asking = status }.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                    .alpha(if (blocked) 0.5f else 1f)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(look.icon, null, Modifier.size(16.dp), tint = if (chosen) look.color else Kit.Faint)
                    Text(look.label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.sp,
                        color = if (chosen) Kit.Ink else Kit.Muted)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null, Modifier.size(15.dp), tint = Kit.Faint)
            Text(current.line, fontFamily = Inter(), fontSize = 12.5.sp, letterSpacing = 0.sp, color = Kit.Muted)
        }
    }
}

/** How the device is reached: when it was connected, last seen, its address and place, what it runs; a printer's connection. */
@Composable
private fun ReachCard(device: DeviceDto, kind: DeviceKind, hostName: String? = null, onChange: (() -> Unit)? = null) {
    val now = Clock.System.now()
    val zone = RestaurantTime.zone
    val lines = when {
        kind == DeviceKind.PRINTER -> {
            val document = device.printerRole == "DOCUMENT"
            val where = when (device.printerConnectionType) {
                "NETWORK" -> listOfNotNull(device.printerIp, device.printerPort?.toString()).joinToString(":").ifBlank { "–" }
                "BLUETOOTH" -> (device.systemPrinterName ?: "–") + (hostName?.let { " · paired with $it" } ?: "")
                else -> (device.systemPrinterName ?: "–") + (hostName?.let { " · on $it" } ?: "")
            }
            listOfNotNull(
                InfoLine(Icons.Outlined.Print, "Kind", com.saporini.mobile_desktop.admin.devices.printerRoleLabel(device.printerRole)),
                InfoLine(Icons.Outlined.Cable, "Connection", connectionLabel(device.printerConnectionType)),
                InfoLine(Icons.Outlined.Lan, if (device.printerConnectionType == "NETWORK") "Address" else "Printer", where),
                InfoLine(Icons.Outlined.Receipt, "Paper", if (document) "A4" else "${device.paperWidthMm ?: "–"} mm"),
                InfoLine(Icons.Outlined.Schedule, "Last answered", device.printerReachedAt?.let { agoText(it, now, zone) } ?: "Not yet",
                    if (device.printerState == "ONLINE") OnlineGreen else Kit.Ink),
                InfoLine(Icons.Outlined.ContentCut, "Cuts the paper", if (device.autoCut == true) "Yes" else "No").takeUnless { document },
                InfoLine(Icons.Outlined.PointOfSale, "Opens a cash drawer", if (device.cashDrawerKickEnabled == true) "Yes" else "No").takeUnless { document })
        }
        kind == DeviceKind.CARD -> listOfNotNull(
            InfoLine(Icons.Outlined.PointOfSale, "Connected to", device.linkedDeviceName ?: "Nothing yet"),
            InfoLine(Icons.Outlined.Cable, "By", when (device.linkType) { "USB" -> "Cable"; "BLUETOOTH" -> "Bluetooth"; else -> "–" }),
            device.linkAddress?.let { InfoLine(Icons.Outlined.Bluetooth, if (device.linkType == "USB") "Port" else "Address", it) })
        kind == DeviceKind.DRAWER -> listOf(InfoLine(Icons.Outlined.Print, "Plugged into", device.linkedDeviceName ?: "Nothing yet"))
        else -> listOfNotNull(
            InfoLine(Icons.Outlined.Link, "Connected", device.connectedAt?.let { dateTimeText(it, zone) } ?: "Not yet"),
            InfoLine(Icons.Outlined.Schedule, "Last seen", if (device.online) "Now" else device.lastSeenAt?.let { agoText(it, now, zone) } ?: "Never",
                if (device.online) OnlineGreen else Kit.Ink),
            InfoLine(Icons.Outlined.Lan, "Address", addressText(device.ipAddress, device.place)),
            InfoLine(Icons.Outlined.Computer, "System", systemText(device.platform, device.osVersion)),
            device.appVersion?.let { InfoLine(Icons.Outlined.Apps, "App version", it) })
    }
    Panel("How it's reached", null,
        Icons.Outlined.Wifi, Kit.Blue, picture = Res.drawable.supplier_place,
        trailing = onChange?.let { change -> { KitButton("Change", change, style = ButtonStyle.SECONDARY) } }) {
        InfoLines(lines)
        if (kind == DeviceKind.PRINTER) Text("Tills and tablets with the app open check it every minute.", fontFamily = Inter(), fontSize = 12.sp,
            lineHeight = 16.sp, letterSpacing = 0.sp, color = Kit.Faint)
    }
}

/** "This computer", "Local network · 192.168.1.40", "Tirana, Albania · 85.12.34.56". */
internal fun addressText(ip: String?, place: String?): String {
    val address = ip?.trim()?.takeIf { it.isNotBlank() } ?: return "–"
    val local = address == "::1" || address == "0:0:0:0:0:0:0:1" || address.startsWith("127.")
    val lan = address.startsWith("10.") || address.startsWith("192.168.") ||
        Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(address) || address.lowercase().startsWith("fe80")
    return when {
        local -> "This computer"
        lan -> "Local network · $address"
        place != null -> "$place · $address"
        else -> address
    }
}

/** "Linux 7.2", "Windows 11", "Android 14": the system without the build's long tail. */
internal fun systemText(platform: String?, version: String?): String {
    val name = platform?.trim().orEmpty()
    if (name.isBlank()) return "–"
    if (name.any { it.isDigit() }) return name
    val short = version?.trim()?.split('.', '-')?.filter { it.isNotBlank() }?.take(2)?.joinToString(".").orEmpty()
    return if (short.isBlank()) name else "$name $short"
}

/** Its code, kind, maker and model, serial and notes; Edit at the right for whoever manages devices. */
@Composable
private fun DetailsCard(device: DeviceDto, state: DevicesState, onEdit: () -> Unit) {
    Panel("Details", null, Icons.Outlined.Info, Kit.Grey,
        picture = Res.drawable.inventory_stock_items,
        trailing = if (state.canEdit) ({ KitButton("Edit", onEdit, style = ButtonStyle.SECONDARY, icon = Icons.Outlined.Edit, enabled = !state.saving) }) else null) {
        InfoLines(listOfNotNull(
            InfoLine(Icons.Outlined.Tag, "Code", device.code),
            InfoLine(Icons.Outlined.Category, "Kind", deviceTypeLabel(device.deviceType)),
            InfoLine(Icons.Outlined.Factory, "Maker and model", listOfNotNull(device.manufacturer, device.model).joinToString(" ").ifBlank { "–" }),
            InfoLine(Icons.Outlined.QrCode2, "Serial", device.serialNumber ?: "–")
        ))
        device.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kit.Canvas).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.StickyNote2, null, Modifier.size(17.dp), tint = Kit.Muted)
                Text(notes, fontFamily = Inter(), fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp, color = Kit.Ink, translate = false)
            }
        }
    }
}

/**
 * A card terminal's connection (user, 2026-11-27: "they work only if they are connected with a till or a tablet, by Bluetooth or
 * cable"): which till or tablet and how, or that it can't take payments until it's connected.
 */
@Composable
private fun TerminalLinkCard(device: DeviceDto, state: DevicesState, model: DevicesScreenModel) {
    val connected = device.linkedDeviceId != null
    // Connect only chooses the till or tablet (user, 2026-11-28: "not edit the info").
    var connecting by remember(device.id) { mutableStateOf(false) }
    if (connecting) TerminalConnectDialog(device, state, model) { connecting = false }
    Panel("Connection", null, Icons.Outlined.PointOfSale, if (connected) Kit.Green else Kit.Amber,
        trailing = if (state.canEdit) ({ KitButton(if (connected) "Change" else "Connect", { connecting = true }, style = ButtonStyle.SECONDARY) }) else null) {
        Text(if (connected) "Card payments on ${device.linkedDeviceName} go to it, by ${if (device.linkType == "USB") "cable" else "Bluetooth"}."
            else "It isn't connected to a till or tablet, so it can't take payments.", fontFamily = Inter(), fontSize = 13.5.sp, lineHeight = 19.sp,
            letterSpacing = 0.sp, color = if (connected) Kit.Ink else Kit.Amber)
        Text("Test mode: no payment provider is connected yet, so the till asks how the card went.", fontFamily = Inter(), fontSize = 12.sp,
            lineHeight = 16.sp, letterSpacing = 0.sp, color = Kit.Faint)
    }
}

/**
 * Floor notifications on this till or tablet (step 6, decided 2026-11-30): food ready and the like show here for everyone,
 * on the PIN screen too, with a short sound. A till in a quiet corner can have them off, or silent.
 */
@Composable
private fun FloorCard(device: DeviceDto, state: DevicesState, model: DevicesScreenModel) {
    Panel("Floor notifications", null, Icons.Outlined.Groups, Kit.Green) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Shows floor notifications", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, letterSpacing = 0.sp, color = Kit.Ink)
                    Text("Food ready and the like, for everyone here, also while it waits for a PIN.", fontFamily = Inter(), fontSize = 12.sp,
                        lineHeight = 16.sp, letterSpacing = 0.sp, color = Kit.Muted)
                }
                com.saporini.mobile_desktop.core.components.KitSwitch(device.showsFloorNotifications,
                    if (state.canEdit) ({ on -> model.setFloor(device.id, on, device.floorSound) }) else null)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Sound", fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, letterSpacing = 0.sp,
                        color = if (device.showsFloorNotifications) Kit.Ink else Kit.Faint)
                    Text("A short sound when one comes in.", fontFamily = Inter(), fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, color = Kit.Muted)
                }
                com.saporini.mobile_desktop.core.components.KitSwitch(device.floorSound,
                    if (state.canEdit && device.showsFloorNotifications) ({ on -> model.setFloor(device.id, device.showsFloorNotifications, on) }) else null,
                    enabled = device.showsFloorNotifications)
            }
        }
    }
}

/** A cash drawer: the printer it's plugged into, and opening it from here. */
@Composable
private fun DrawerCard(device: DeviceDto, state: DevicesState, model: DevicesScreenModel) {
    val plugged = device.linkedDeviceId != null
    Panel("Printer", null, Icons.Outlined.Print, if (plugged) Kit.Green else Kit.Amber,
        trailing = if (state.canEdit) ({ KitButton(if (plugged) "Change" else "Choose", { model.editConnection(device.id) }, style = ButtonStyle.SECONDARY) }) else null) {
        Text(if (plugged) "Plugged into ${device.linkedDeviceName}. It opens on cash payments at the tills that print there."
            else "It isn't plugged into a printer, so it can't open.", fontFamily = Inter(), fontSize = 13.5.sp, lineHeight = 19.sp,
            letterSpacing = 0.sp, color = if (plugged) Kit.Ink else Kit.Amber)
        if (plugged) KitButton("Open the drawer", { model.openDrawer(device) }, icon = Icons.Outlined.PointOfSale, style = ButtonStyle.SECONDARY)
    }
}
