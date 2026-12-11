package com.saporini.mobile_desktop.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import cafe.adriel.voyager.navigator.LocalNavigator
import com.saporini.mobile_desktop.core.i18n.Text
import com.saporini.mobile_desktop.core.theme.Inter
import org.koin.compose.getKoin
import kotlin.time.Clock
import kotlin.time.Instant

// The bell in the top bars: shows how many notifications are unread and opens the list. A click on one opens where it
// belongs and marks what it's about (rememberNotificationOpener); [onOpen] replaces that only where a screen needs to.
@Composable
fun NotificationBell(
    onOpen: ((StaffNotification) -> Unit)? = null,
    buttonSize: Dp = 42.dp,
    iconSize: Dp = 30.dp,
    tint: Color = Color(0xFF3D4342)
) {
    val center = getKoin().getOrNull<NotificationCenter>()
    val state by (center?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(NotificationsState()) }).collectAsState()
    var open by remember { mutableStateOf(false) }
    val opener = rememberNotificationOpener()
    val navigator = LocalNavigator.current
    Box {
        Box(contentAlignment = Alignment.TopEnd) {
            IconButton(onClick = { open = true }, modifier = Modifier.size(buttonSize)) {
                Icon(Icons.Outlined.NotificationsNone, "Notifications", Modifier.size(iconSize), tint = tint)
            }
            val unread = state.unreadCount
            if (unread > 0) {
                Badge(modifier = Modifier.offset(x = (-1).dp, y = 2.dp), containerColor = Color(0xFFFF1414), contentColor = Color.White) {
                    Text(if (unread > 99) "99+" else unread.toString(), fontFamily = Inter(), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                }
            }
        }
        // A plain pop-up: a drop-down menu adds space at its top and bottom, which left a band under the last notification.
        if (open) {
            // The 12 dp round the card is room for its shadow, so the card itself lines up with the bell.
            val density = LocalDensity.current
            val drop = with(density) { (buttonSize + 8.dp - 12.dp).roundToPx() }
            val side = with(density) { 12.dp.roundToPx() }
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(side, drop),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true)
            ) {
                Box(Modifier.padding(12.dp).shadow(10.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
                    .background(Color.White).padding(top = 8.dp)) {
                    NotificationPanel(
                        state = state,
                        onMarkAllRead = { center?.markAllRead() },
                        onOpen = { note ->
                            open = false
                            if (onOpen != null) { center?.markRead(note); onOpen(note) } else opener(note)
                        },
                        onSettings = { open = false; openProfileOn(navigator, "NOTIFICATIONS") }
                    )
                }
            }
        }
    }
}

// "Just now", "5 min ago", "2 h ago", "Yesterday", then the days.
internal fun timeAgo(iso: String?): String {
    val at = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return ""
    val minutes = (Clock.System.now() - at).inWholeMinutes
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        minutes < 48 * 60 -> "Yesterday"
        else -> "${minutes / (24 * 60)} days ago"
    }
}
