package com.saporini.mobile_desktop.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saporini.mobile_desktop.notifications.ArrivalCard
import com.saporini.mobile_desktop.notifications.FloorStrip
import com.saporini.mobile_desktop.notifications.NotificationPanel
import com.saporini.mobile_desktop.notifications.NotificationsState
import com.saporini.mobile_desktop.notifications.sampleNotifications
import kotlin.test.Test

// Step 6's notifications in the agreed look, with made-up ones (long words included, to see how they fold).
class NotificationsGalleryTest {
    @Test
    fun looks() = gallery {
        val notes = sampleNotifications()
        render("notifications-looks", width = 1300, height = 900,
            required = listOf("Notifications", "T07: ready to serve", "Account locked: Klea Dervishi", "On the floor now")) {
            Row(Modifier.fillMaxSize().background(Color(0xFFF2F4F1)).padding(28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Box(Modifier.shadow(10.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(top = 8.dp)) {
                    NotificationPanel(NotificationsState(items = notes, unreadCount = notes.count { !it.read }, available = true), {}, {}, {})
                }
                Column(Modifier.width(440.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ArrivalCard(notes[0], {}, {})
                    ArrivalCard(notes[1], {}, {})
                    FloorStrip(notes.filter { it.floor } + notes[6])
                }
            }
        }
    }

    @Test
    fun emptyAndLoading() = gallery {
        render("notifications-empty", width = 1000, height = 640, required = listOf("You're all caught up")) {
            Row(Modifier.fillMaxSize().background(Color(0xFFF2F4F1)).padding(28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Box(Modifier.background(Color.White)) { NotificationPanel(NotificationsState(available = true), {}, {}) }
                Box(Modifier.background(Color.White)) { NotificationPanel(NotificationsState(loading = true, available = true), {}, {}) }
            }
        }
    }
}
