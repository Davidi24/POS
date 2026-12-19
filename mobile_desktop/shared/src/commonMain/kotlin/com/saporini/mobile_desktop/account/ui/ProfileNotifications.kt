package com.saporini.mobile_desktop.account.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saporini.mobile_desktop.core.components.Kit
import com.saporini.mobile_desktop.core.components.KitSwitch
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import com.saporini.mobile_desktop.notifications.NotificationApi
import com.saporini.mobile_desktop.notifications.NotificationJump
import com.saporini.mobile_desktop.notifications.NotificationPreferenceDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/** The kinds a person switches on or off for their phone, as the server sorts notifications (NotificationKinds). */
private val PhoneKinds = listOf(
    Triple("KITCHEN", "Kitchen", "Food ready at the pass for your tables."),
    Triple("TABLES", "Tables", "Unusual seating, tables nobody acted on."),
    Triple("BOOKINGS", "Bookings", "Bookings that need a look, guests arriving."),
    Triple("PAYMENTS", "Orders and payments", "Orders closed as unpaid, someone changing your order."),
    Triple("REQUESTS", "Requests", "Answers to the problems you reported."),
    Triple("DEVICES", "Devices", "A device asking to be connected."),
    Triple("SHIFT", "My shift", "Your shifts.")
)

/**
 * Profile → Notifications (step 6, decided 2026-11-30): which notifications reach your phone. The bell in the app always
 * keeps everything; security alerts always reach you and can't be switched off. On a PIN sign-in only to look at.
 */
@Composable
internal fun PhoneNotificationsCard(locked: Boolean) {
    val api = getKoin().getOrNull<NotificationApi>()
    val scope = rememberCoroutineScope()
    var off by remember { mutableStateOf<Set<String>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(api) {
        if (api == null) return@LaunchedEffect
        try {
            off = api.preferences().filter { it.channel == "PUSH" && !it.enabled }.map { it.eventCode }.toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = "Your choices couldn't be loaded."
            off = emptySet()
        }
    }
    ProfileCard("On your phone", Icons.Outlined.Smartphone, note = "What reaches your phone, even with the app closed. The bell in the app keeps everything.") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            problem?.let { NoteLine(it) }
            KindLine("Security", "An account locked, a till paused, a device outside the restaurant's network. Always on.", checked = true, onChange = null,
                icon = true)
            PhoneKinds.forEach { (code, name, line) ->
                val now = off
                KindLine(name, line, checked = now != null && code !in now, onChange = if (locked || now == null || api == null) null else { on ->
                    val before = now
                    off = if (on) now - code else now + code
                    scope.launch {
                        try {
                            api.savePreferences(listOf(NotificationPreferenceDto("PUSH", code, on)))
                            problem = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            off = before
                            problem = "That didn't save. Try again."
                        }
                    }
                })
            }
            NoteLine("Phones get these once the restaurant's phone app is connected to Google's push service.")
        }
    }
}

@Composable
private fun KindLine(name: String, line: String, checked: Boolean, onChange: ((Boolean) -> Unit)?, icon: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.sp, color = Kit.Ink)
                if (icon) Icon(Icons.Outlined.Lock, null, Modifier.size(13.dp), tint = Kit.Muted)
            }
            Text(line, fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = Kit.Muted)
        }
        KitSwitch(checked, onChange, enabled = onChange != null || checked)
    }
}

@Composable
private fun NoteLine(text: String) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Kit.Canvas).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = Kit.Muted)
        Text(text, Modifier.weight(1f), fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = Kit.Muted)
    }
}

/**
 * Profile → My problems (step 6): what this person reported from this restaurant, newest first, with where it is (Open,
 * Assigned, In progress, Solved) and the answer. The one a notification pointed at has a green frame.
 */
@Composable
internal fun MyProblemsCard(restaurantId: String?) {
    val api = getKoin().getOrNull<NotificationApi>()
    var list by remember { mutableStateOf<List<com.saporini.mobile_desktop.admin.people.PlatformRequestDto>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val marked = remember { NotificationJump.myProblem.also { NotificationJump.myProblem = null } }
    LaunchedEffect(api, restaurantId) {
        if (api == null || restaurantId.isNullOrBlank()) { list = emptyList(); return@LaunchedEffect }
        try {
            list = api.myProblems(restaurantId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = "Your problems couldn't be loaded."
            list = emptyList()
        }
    }
    ProfileCard("My problems", Icons.Outlined.History, note = "Report one from the profile menu: Report a problem.") {
        val items = list
        when {
            items == null -> repeat(3) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(58.dp).clip(RoundedCornerShape(12.dp)).background(Kit.Tint))
            }
            problem != null -> NoteLine(problem!!)
            items.isEmpty() -> NoteLine("You haven't reported a problem.")
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { request -> key(request.id) { ProblemLine(request, request.id == marked) } }
            }
        }
    }
}

@Composable
private fun ProblemLine(request: com.saporini.mobile_desktop.admin.people.PlatformRequestDto, marked: Boolean) {
    val (stage, color) = when {
        request.status != "PENDING" -> "Solved" to Color(0xFF16A34A)
        request.startedAt != null -> "In progress" to Color(0xFFD97706)
        request.assignedToName != null -> "Assigned" to Color(0xFF2563EB)
        else -> "Open" to Color(0xFF6F736E)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
            .border(if (marked) 2.dp else 1.dp, if (marked) Kit.Green else Kit.Border, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(color))
                Text(stage, fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.sp, color = color)
            }
            Text(com.saporini.mobile_desktop.notifications.timeAgo(request.createdAt), Modifier.weight(1f), fontFamily = Inter(), fontSize = 11.5.sp,
                letterSpacing = 0.sp, color = Kit.Muted)
        }
        Text(request.note ?: "A problem", fontFamily = Inter(), fontSize = 13.5.sp, lineHeight = 19.sp, letterSpacing = 0.sp, color = Kit.Ink,
            maxLines = if (marked) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        request.decisionNote?.takeIf { it.isNotBlank() }?.let { answer ->
            Text("Answer: $answer", fontFamily = Inter(), fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = Kit.Muted,
                maxLines = if (marked) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        }
        request.assignedToName?.takeIf { request.status == "PENDING" }?.let {
            Text("$it is on it.", fontFamily = Inter(), fontSize = 12.sp, letterSpacing = 0.sp, color = Kit.Muted)
        }
    }
}
