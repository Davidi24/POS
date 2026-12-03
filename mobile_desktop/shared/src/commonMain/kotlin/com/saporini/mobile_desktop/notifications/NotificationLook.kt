package com.saporini.mobile_desktop.notifications

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TableRestaurant
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.withLink
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.fadingEdges
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import mobile_desktop.shared.generated.resources.Res
import mobile_desktop.shared.generated.resources.auth_account_locked
import mobile_desktop.shared.generated.resources.reservation_desk
import mobile_desktop.shared.generated.resources.role_security
import mobile_desktop.shared.generated.resources.settings_notifications
import mobile_desktop.shared.generated.resources.settings_payments
import mobile_desktop.shared.generated.resources.settings_tables
import mobile_desktop.shared.generated.resources.shifts_needs_review
import mobile_desktop.shared.generated.resources.shifts_planned
import mobile_desktop.shared.generated.resources.workspace_kds
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// The look agreed with the user on 2026-11-30 (step 6), now on the real notifications.

private val Ink = Color(0xFF1F2322)
private val Muted = Color(0xFF6F736E)
private val Faint = Color(0xFF9A9C97)
private val Green = Color(0xFF4F7942)
private val Line = Color(0xFFE2E4E0)
// Under the chips: the lighter line the user liked (2026-11-30); the day headings and the rows have the darker one.
private val HeadLine = Color(0xFFEDEEEB)
private val Urgent = Color(0xFFDC2626)
// "See more" / "See less": a stronger grey than the message, not green (user, 2026-11-30).
private val MoreLink = Color(0xFF3F4441)

/** What a notification is about: its colour, its 3D picture and the word on its tag (the server's NotificationKinds). */
internal enum class NoteKind(val label: String, val accent: Color, val picture: DrawableResource) {
    KITCHEN("Kitchen", Color(0xFFD15F00), Res.drawable.workspace_kds),
    TABLES("Tables", Color(0xFF147A25), Res.drawable.settings_tables),
    BOOKINGS("Bookings", Color(0xFF8B5CF6), Res.drawable.reservation_desk),
    PAYMENTS("Orders", Color(0xFF2563EB), Res.drawable.settings_payments),
    SECURITY("Security", Urgent, Res.drawable.auth_account_locked),
    REQUESTS("Requests", Color(0xFFC026D3), Res.drawable.shifts_needs_review),
    DEVICES("Devices", Color(0xFF475569), Res.drawable.role_security),
    SHIFT("My shift", Color(0xFF0F766E), Res.drawable.shifts_planned),
    // Questions and news about other people's shifts, for the managers (step 7).
    TEAM_SHIFTS("Team shifts", Color(0xFF0E7490), Res.drawable.shifts_needs_review),
    OTHER("Other", Color(0xFF6F736E), Res.drawable.settings_notifications);

    companion object {
        /** By event code, as the server sorts them for the phone switches. */
        fun of(eventCode: String): NoteKind {
            val code = eventCode.uppercase()
            return when {
                code.startsWith("SECURITY_") -> SECURITY
                code == "ORDER_READY" || code.startsWith("KDS") -> KITCHEN
                code.startsWith("TABLE") || code.startsWith("SPECIAL_CASE") -> TABLES
                code.startsWith("RESERVATION") || code.startsWith("BOOKING") -> BOOKINGS
                code.startsWith("PAYMENT") || code.startsWith("ORDER") -> PAYMENTS
                code.startsWith("REQUEST") -> REQUESTS
                code.startsWith("DEVICE") -> DEVICES
                code.startsWith("SHIFT_TEAM") -> TEAM_SHIFTS
                code.startsWith("SHIFT") -> SHIFT
                else -> OTHER
            }
        }
    }
}

internal val StaffNotification.noteKind: NoteKind get() = NoteKind.of(eventCode)

// ------------------------------------------------------------------------------------------------- The bell's list

/** What the bell opens: the notifications by day, a filter per kind, unread ones tinted. */
@Composable
internal fun NotificationPanel(
    state: NotificationsState,
    onMarkAllRead: () -> Unit,
    onOpen: (StaffNotification) -> Unit,
    onSettings: (() -> Unit)? = null
) {
    val notes = state.items
    var filter by remember { mutableStateOf<NoteKind?>(null) }
    val unread = state.unreadCount
    val shown = notes.filter { filter == null || it.noteKind == filter }
    Column(Modifier.width(440.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Notifications", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Ink)
            if (unread > 0) {
                Spacer(Modifier.width(8.dp))
                Text(if (unread > 99) "99+ new" else "$unread new",
                    Modifier.clip(RoundedCornerShape(50)).background(Green.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Green)
            }
            Spacer(Modifier.weight(1f))
            if (unread > 0) {
                Text("Mark all as read",
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onMarkAllRead).padding(horizontal = 8.dp, vertical = 6.dp),
                    fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Green)
            }
            if (onSettings != null) IconButton(onClick = onSettings, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.Settings, "Notification settings", Modifier.size(19.dp), tint = Muted)
            }
        }
        if (notes.isNotEmpty()) KindChips(notes, filter) { filter = it }
        HorizontalDivider(color = HeadLine)
        // A fixed height: a scrollbar can't say how tall it is, and the scrollbar lies over the rows' right edge (user, 2026-11-30).
        val listScroll = rememberScrollState()
        Box(Modifier.height(500.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(listScroll)) {
                when {
                    notes.isEmpty() && state.loading -> LoadingNotes()
                    notes.isEmpty() && !state.available -> EmptyNotes("Notifications aren't on here", "Sign in to a restaurant to get them.", offline = true)
                    shown.isEmpty() -> EmptyNotes(if (filter == null) "You're all caught up" else "Nothing here", null)
                }
                shown.groupBy { dayOf(it.createdAt) }.forEach { (day, items) ->
                    Text(day.uppercase(), Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp),
                        fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 10.5.sp, letterSpacing = 0.8.sp, color = Faint)
                    HorizontalDivider(color = Line)
                    items.forEach { note ->
                        key(note.id) { NoteRow(note) { onOpen(note) } }
                        HorizontalDivider(color = Line)
                    }
                }
            }
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                com.saporini.mobile_desktop.core.ui.PlatformSolidScrollbar(listScroll, Modifier.fillMaxHeight().width(6.dp))
            }
        }
    }
}

@Composable
private fun KindChips(notes: List<StaffNotification>, chosen: NoteKind?, onPick: (NoteKind?) -> Unit) {
    val scroll = rememberScrollState()
    // The chosen chip slides to the middle, as the sliding rows do on phones (user, 2026-11-30).
    val spans = remember { androidx.compose.runtime.mutableStateMapOf<NoteKind?, Pair<Int, Int>>() }
    com.saporini.mobile_desktop.core.components.CenterChosen(scroll, chosen, spans)
    val place = { kind: NoteKind? -> Modifier.onGloballyPositioned { spans[kind] = it.positionInParent().x.roundToInt() to it.size.width } }
    Row(Modifier.fillMaxWidth().fadingEdges(scroll).horizontalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("All", notes.size, null, chosen == null, place(null)) { onPick(null) }
        NoteKind.entries.forEach { kind ->
            val count = notes.count { it.noteKind == kind }
            if (count > 0) Chip(kind.label, count, kind.accent, chosen == kind, place(kind)) { onPick(kind) }
        }
    }
}

@Composable
private fun Chip(label: String, count: Int, accent: Color?, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = accent ?: Ink
    Row(
        modifier.height(28.dp).clip(RoundedCornerShape(50))
            .background(if (chosen) tint.copy(alpha = 0.12f) else Color(0xFFF4F5F3))
            .border(1.dp, if (chosen) tint.copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (accent != null) Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        Text(label, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (chosen) tint else Ink)
        Text(if (count > 99) "99+" else "$count", fontFamily = Inter(), fontSize = 11.sp, color = Muted)
    }
}

@Composable
private fun NoteRow(note: StaffNotification, onClick: () -> Unit) {
    val kind = note.noteKind
    // Long words (user, 2026-11-30): the title takes two lines, the message one line ending in "…" ("only one line, it lets
    // you know there's more"); "See more" right after a cut message's "…" opens it whole, ending in a "See less" link that closes it (user: "put a link, so you
    // know it can be expanded"), a click anywhere else on the row opens where it belongs; names and tables are capped; the server keeps titles ≤ 150 and messages ≤ 600.
    var expanded by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(if (note.read) Color.White else toneOf(note).copy(alpha = if (note.urgent) 0.075f else 0.045f))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Picture(kind, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(note.title, fontFamily = Inter(), fontWeight = if (note.read) FontWeight.SemiBold else FontWeight.Bold,
                fontSize = 15.sp, lineHeight = 19.sp, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note.message.isNotBlank()) {
                if (expanded) {
                    // The whole message with "See less" at the end of its last line, as a link.
                    val whole = androidx.compose.ui.text.buildAnnotatedString {
                        append(com.saporini.mobile_desktop.core.i18n.tr(note.message))
                        append(" ")
                        withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("less",
                            androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = MoreLink, fontWeight = FontWeight.SemiBold))
                        ) { expanded = false }) { append(com.saporini.mobile_desktop.core.i18n.tr("See less")) }
                    }
                    Text(whole, fontFamily = Inter(), fontSize = 11.5.sp, lineHeight = 15.5.sp, color = Muted)
                } else {
                    // One line ending in "…", then "See more" right after it on the same line.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(note.message, Modifier.weight(1f, fill = false), fontFamily = Inter(), fontSize = 11.5.sp, lineHeight = 15.5.sp,
                            color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { cut = it.hasVisualOverflow })
                        if (cut) {
                            Text("See more", Modifier.padding(start = 4.dp).clip(RoundedCornerShape(4.dp)).clickable { expanded = true },
                                fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 15.5.sp, color = MoreLink, maxLines = 1)
                        }
                    }
                }
            }
            MetaLine(note)
        }
        // On the right, one column (user, 2026-11-30): the person on top, the time and the unread dot under it.
        Column(Modifier.widthIn(max = 120.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            note.personName?.let { PersonTag(it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shortAgo(note.createdAt), fontFamily = Inter(), fontSize = 11.sp, color = Faint, maxLines = 1)
                if (!note.read) Box(Modifier.size(8.dp).clip(CircleShape).background(kind.accent))
            }
        }
    }
}

/** The tags under a notification: its kind, Urgent, the table, and "Everyone on the floor". */
@Composable
private fun MetaLine(note: StaffNotification) {
    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Tag(note.noteKind.label, note.noteKind.accent)
        if (note.urgent) UrgentTag()
        note.tableLabel?.let { TableTag(it) }
        if (note.floor) FloorTag()
    }
}

@Composable
private fun Tag(text: String, color: Color, filled: Boolean = false) {
    Text(text, Modifier.clip(RoundedCornerShape(6.dp)).background(if (filled) color else color.copy(alpha = 0.1f)).padding(horizontal = 6.dp, vertical = 2.dp),
        fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = if (filled) Color.White else color, maxLines = 1)
}

/** "Urgent", after the kind, pulsing so it catches the eye. */
@Composable
private fun UrgentTag() {
    val pulse = rememberInfiniteTransition()
    val glow by pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse))
    Box(Modifier.graphicsLayer { alpha = glow; scaleX = 0.94f + 0.06f * glow; scaleY = 0.94f + 0.06f * glow }) {
        Tag("Urgent", Urgent, filled = true)
    }
}

@Composable
private fun TableTag(table: String) {
    Row(Modifier.widthIn(max = 110.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFF1F2EF)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Outlined.TableRestaurant, null, Modifier.size(11.dp), tint = Muted)
        Text(table, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, color = Ink, translate = false,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PersonTag(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(faceColor(name)), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 9.sp, color = Color.White, translate = false)
        }
        Text(name, fontFamily = Inter(), fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Ink, translate = false,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FloorTag() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(Icons.Outlined.Groups, null, Modifier.size(13.dp), tint = Faint)
        Text("Everyone on the floor", fontFamily = Inter(), fontSize = 10.5.sp, color = Faint, maxLines = 1)
    }
}

private fun faceColor(name: String): Color = listOf(Color(0xFF2563EB), Color(0xFFD15F00), Color(0xFF7C3AED), Color(0xFF0F766E), Color(0xFFBE185D))
    .let { it[name.sumOf { c -> c.code } % it.size] }

/** Grey when it's urgent, green otherwise: the only two background colours (user, 2026-11-30). */
private fun toneOf(note: StaffNotification): Color = if (note.urgent) Color(0xFF5F635E) else Green

/** The kind's 3D picture on its own, no tile behind it (user, 2026-11-30). */
@Composable
private fun Picture(kind: NoteKind, size: Dp) {
    Image(painterResource(kind.picture), null, Modifier.size(size))
}

@Composable
private fun EmptyNotes(title: String, line: String?, offline: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 34.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(if (offline) Icons.Outlined.CloudOff else Icons.Outlined.NotificationsNone, null, Modifier.size(30.dp), tint = if (offline) Muted else Green)
        Text(title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ink)
        line?.let { Text(it, fontFamily = Inter(), fontSize = 12.sp, color = Muted) }
    }
}

/** Shapes like the rows while the first list loads (never a spinner). */
@Composable
private fun LoadingNotes() {
    val pulse = rememberInfiniteTransition()
    val alpha by pulse.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
    Column(Modifier.graphicsLayer { this.alpha = alpha }) {
        repeat(5) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFEDEFEA)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFEDEFEA)))
                    Box(Modifier.fillMaxWidth(0.9f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFF2F3F0)))
                }
            }
            HorizontalDivider(color = Line)
        }
    }
}

// "Today", "Yesterday", then the date.
private fun dayOf(iso: String?): String {
    val at = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return "Earlier"
    val zone = TimeZone.currentSystemDefault()
    val day = at.toLocalDateTime(zone).date
    val today = Clock.System.now().toLocalDateTime(zone).date
    return when ((today.toEpochDays() - day.toEpochDays()).toInt()) {
        0 -> "Today"
        1 -> "Yesterday"
        else -> "${day.day} ${day.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} ${day.year}"
    }
}

// "now", "4 min", "2 h", "Yesterday", "3 days" (the row has little room on the right).
private fun shortAgo(iso: String?): String {
    val at = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return ""
    val minutes = (Clock.System.now() - at).inWholeMinutes
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} h"
        minutes < 48 * 60 -> "Yesterday"
        else -> "${minutes / (24 * 60)} days"
    }
}

// ------------------------------------------------------------------------------------- Pop-up while the app is open

/** The cards that come up bottom left when notifications arrive while the app is open; each hides itself after a while. */
@Composable
internal fun NotificationArrivalQueue(
    notifications: List<StaffNotification>,
    onDismiss: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val open = rememberNotificationOpener()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        notifications.forEach { note ->
            key(note.id) {
                LaunchedEffect(note.id) {
                    delay(if (note.urgent) 12_000 else 6_000)
                    onDismiss(note.id)
                }
                ArrivalCard(note, onOpen = { onDismiss(note.id); open(note) }, onDismiss = { onDismiss(note.id) })
            }
        }
    }
}

@Composable
internal fun ArrivalCard(note: StaffNotification, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val accent = if (note.urgent) Urgent else note.noteKind.accent
    Row(
        modifier.widthIn(max = 430.dp).fillMaxWidth().shadow(18.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, accent.copy(alpha = if (note.urgent) 0.55f else 0.25f), RoundedCornerShape(16.dp))
    ) {
        Box(Modifier.width(5.dp).height(128.dp).background(accent))
        Row(Modifier.weight(1f).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Picture(note.noteKind, 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(note.title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (note.message.isNotBlank()) {
                    Text(note.message, fontFamily = Inter(), fontSize = 11.5.sp, lineHeight = 15.5.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                MetaLine(note)
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Open", Modifier.clip(RoundedCornerShape(8.dp)).background(if (note.urgent) Urgent else Green).clickable(onClick = onOpen)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                        fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.White)
                    Text("Later", Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, Line, RoundedCornerShape(8.dp)).clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                        fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Ink)
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) { Icon(Icons.Outlined.Close, "Dismiss", Modifier.size(17.dp), tint = Muted) }
        }
    }
}

// ----------------------------------------------------------------------------------- A locked shared till or tablet

/** On a till waiting for a PIN: the floor's notifications stay in sight for everyone walking past (newest first). */
@Composable
internal fun FloorStrip(notes: List<StaffNotification>, modifier: Modifier = Modifier) {
    if (notes.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Groups, null, Modifier.size(16.dp), tint = Muted)
            Text("On the floor now", fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink)
        }
        notes.take(4).forEach { note ->
            key(note.id) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
                        .border(1.dp, note.noteKind.accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Picture(note.noteKind, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(note.title, fontFamily = Inter(), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(note.personName?.let { "$it's table" }, shortAgo(note.createdAt)).joinToString(" · "),
                            fontFamily = Inter(), fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------- Made-up ones, to look at

/** Made-up notifications for the look checks, long words included. */
internal fun sampleNotifications(): List<StaffNotification> {
    val now = Clock.System.now()
    fun ago(minutes: Long) = (now - minutes.minutes).toString()
    return listOf(
        StaffNotification("1", "ORDER_READY", "T07: ready to serve", "Margherita, Caesar salad ready at the pass for order #1041.", "ORDER", "o1",
            ago(1), read = false, personName = "Marco Bianchi", tableLabel = "T07", floor = true),
        StaffNotification("2", "SECURITY_ACCOUNT_LOCKED", "Account locked: Klea Dervishi",
            "Klea Dervishi's account was locked for 15 minutes after too many wrong passwords. If it wasn't them, change their password.",
            "USER", "u1", ago(9), read = false, personName = "Klea Dervishi", urgent = true),
        StaffNotification("3", "ORDER_CHANGED_BY_OTHER", "Sara Basha changed your order #1041 (T07)", "Sara Basha added a dish on your order #1041 (T07).",
            "ORDER", "o1", ago(12), read = false, personName = "Sara Basha", tableLabel = "T07"),
        StaffNotification("4", "SECURITY_OUTSIDE_NETWORK", "Bar till was outside the restaurant's network",
            "A PIN sign-in on Bar till was refused: it was on another network (85.12.4.0/24). If it's yours, add that network in Settings → Devices & printing.",
            "DEVICE", "d1", ago(22), read = false, urgent = true),
        StaffNotification("5", "RESERVATION_REVIEW", "A booking needs a look",
            "The Hoxha family's booking for 6 at 13:30 was checked in and never seated. A very long note follows so the row has to fold it: the guests asked for a quiet corner, a high chair, no nuts in anything, and a cake brought out at the end with candles.",
            "RESERVATION", "r1", ago(35), read = true, tableLabel = "T15"),
        StaffNotification("6", "ORDER_CLOSED_UNPAID", "Order #1038 closed as unpaid", "46.50 EUR not paid at T03 (Main Branch): Guests left. Closed by Ilir Marku.",
            "ORDER", "o2", ago(70), read = true, personName = "Ilir Marku", tableLabel = "T03"),
        StaffNotification("7", "TABLE_SEATING_OVER_LIMIT", "Unusual seating at T04 + T05 + T06 + T07 + T08", "9 guests at T04 + T05 + T06 + T07 + T08.",
            "TABLE", "t1", ago(130), read = true, tableLabel = "T04 + T05 + T06 + T07 + T08"),
        StaffNotification("8", "REQUEST_SOLVED", "Your problem was solved", "You wrote: “The receipt printer cuts the logo”. “We set the paper to 80 mm, the logo fits now.”",
            "PLATFORM_REQUEST", "p1", ago(60 * 26), read = true, personName = "Elira Kola")
    )
}
