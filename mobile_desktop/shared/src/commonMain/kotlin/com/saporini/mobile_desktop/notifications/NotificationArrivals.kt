package com.saporini.mobile_desktop.notifications

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saporini.mobile_desktop.core.session.TokenStore
import com.saporini.mobile_desktop.core.ui.SystemNotifier
import com.saporini.mobile_desktop.core.ui.isPhoneWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.koin.compose.getKoin

/** The floor's notifications on this till or tablet (the PIN screen shows them; step 6). */
object FloorNotes {
    var items by mutableStateOf<List<StaffNotification>>(emptyList())
}

/**
 * Notifications arriving while the app is open, wherever the person is (step 6): a card bottom left that opens where it
 * belongs; when the app isn't in front, the computer's own pop-up. On a connected till or tablet the floor's notifications
 * too, with a short sound unless switched off on the device. Sits once in the app, beside the screens.
 */
@Composable
fun NotificationArrivals(signedIn: Boolean) {
    val center = getKoin().getOrNull<NotificationCenter>()
    val api = getKoin().getOrNull<NotificationApi>()
    val opener = rememberNotificationOpener()
    var shown by remember { mutableStateOf<List<StaffNotification>>(emptyList()) }
    val arrive: (StaffNotification) -> Unit = { note ->
        if (SystemNotifier.appInBackground()) {
            SystemNotifier.show(note.title, note.message) { opener(note) }
        }
        shown = (shown.filterNot { it.id == note.id } + note).takeLast(3)
    }
    LaunchedEffect(center, signedIn) {
        if (!signedIn) { shown = emptyList(); return@LaunchedEffect }
        center?.arrivals?.collect { arrive(it) }
    }
    // A till or tablet: the floor's notifications every 10 s (its device secret; also while locked on the PIN screen).
    val till by TokenStore.till.collectAsState()
    LaunchedEffect(till?.deviceId, api) {
        // Tills and tablets only: a kitchen screen or a guest display shows no floor notifications.
        val device = till?.takeIf { it.type == null || it.type.uppercase() in setOf("POS_TERMINAL", "TERMINAL", "TABLET") }
            ?: run { FloorNotes.items = emptyList(); return@LaunchedEffect }
        if (api == null) return@LaunchedEffect
        var seen: Set<String>? = null
        while (true) {
            try {
                val feed = api.floor(device.deviceId, device.secret)
                val notes = if (feed.on) feed.notifications.map { it.toStaffNotification() } else emptyList()
                val fresh = seen?.let { known -> notes.filter { it.id !in known } }.orEmpty()
                seen = notes.map { it.id }.toSet() + (seen ?: emptySet())
                FloorNotes.items = notes
                if (fresh.isNotEmpty()) {
                    if (feed.sound) SystemNotifier.floorSound()
                    if (signedIn) fresh.forEach(arrive)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Offline for a moment: the strip keeps what it had.
            }
            delay(10_000)
        }
    }
    if (shown.isEmpty()) return
    val phone = isPhoneWindow()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        NotificationArrivalQueue(
            notifications = shown,
            onDismiss = { id -> shown = shown.filterNot { it.id == id } },
            modifier = Modifier.padding(start = if (phone) 12.dp else 28.dp, end = if (phone) 12.dp else 0.dp, bottom = if (phone) 96.dp else 28.dp)
        )
    }
}
