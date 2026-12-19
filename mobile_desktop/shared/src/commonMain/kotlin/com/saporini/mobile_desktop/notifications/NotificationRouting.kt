package com.saporini.mobile_desktop.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.LocalNavigator
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import com.saporini.mobile_desktop.core.session.SessionManager
import com.saporini.mobile_desktop.core.session.Workspace
import com.saporini.mobile_desktop.core.session.accessibleWorkspaces
import com.saporini.mobile_desktop.core.session.isPlatformAdmin
import org.koin.compose.getKoin
import org.koin.compose.koinInject

/**
 * Where a clicked notification goes (step 6, user 2026-11-30: "it redirects me to the right page with exactly what I should
 * do, and emphasizes what it came for"). Each place picks up what it's about and marks it:
 * - a booking → POS → Reservations, the booking opened;
 * - an order (food ready, someone changed it) → POS → Orders, the order opened and its card flashing;
 * - an order closed as unpaid → POS → History, that order;
 * - a table (unusual seating, no action taken) → POS → Tables, the table pulsing with a pill;
 * - a device (a till paused, outside the network, a connect request) → Admin Hub → Devices, that device's page;
 * - an account locked → Admin Hub → Audit log, that person's changes;
 * - a request → the Requests board with that ticket flashing (support admins), or My problems with it (whoever sent it).
 */
enum class NoteTarget { POS, DEVICES, AUDIT_LOG, REQUESTS, MY_PROBLEMS, NONE }

fun targetOf(note: StaffNotification, user: CurrentUserResponse?): NoteTarget {
    val type = note.referenceType?.uppercase()
    return when {
        type == "PLATFORM_REQUEST" -> if (isPlatformAdmin(user)) NoteTarget.REQUESTS else NoteTarget.MY_PROBLEMS
        type == "RESERVATION" || type == "ORDER" || type == "TABLE" -> NoteTarget.POS
        type == "DEVICE" || note.eventCode.startsWith("DEVICE") -> NoteTarget.DEVICES
        type == "USER" -> NoteTarget.AUDIT_LOG
        else -> NoteTarget.NONE
    }
}

/** What the place a notification opened should mark; each place clears its part once it has. */
object NotificationJump {
    /** Admin Hub: the section to open ("DEVICES" or "AUDIT_LOGS"). */
    var adminSection by mutableStateOf<String?>(null)
    /** Admin Hub → Devices: the device to open. */
    var deviceId by mutableStateOf<String?>(null)
    /** Admin Hub → Audit log: whose changes to show. */
    var auditPerson by mutableStateOf<String?>(null)
    /** The Requests board: the ticket to flash. */
    var requestId by mutableStateOf<String?>(null)
    /** My problems: open, with this one marked. */
    var myProblem by mutableStateOf<String?>(null)
    /** Profile: the place it opens on ("NOTIFICATIONS", "PROBLEMS"). */
    var profileSection by mutableStateOf<String?>(null)
}

/** Opens Profile on one of its places, from wherever the person is (the way the profile menu does). */
fun openProfileOn(navigator: cafe.adriel.voyager.navigator.Navigator?, section: String) {
    NotificationJump.profileSection = section
    navigator?.let { generateSequence(it) { n -> n.parent }.last().push(com.saporini.mobile_desktop.account.ui.ProfileScreen) }
}

/** Opens a notification where it belongs (marks it read first). */
@Composable
fun rememberNotificationOpener(): (StaffNotification) -> Unit {
    val navigator = LocalNavigator.current
    val center = getKoin().getOrNull<NotificationCenter>()
    val user by koinInject<SessionManager>().currentUser.collectAsState()
    return opener@{ note ->
        center?.markRead(note)
        val may = { workspace: Workspace -> user?.let { workspace in accessibleWorkspaces(it) } == true }
        // MOCK (step 7): made-up shift messages open their own windows or My shift.
        if (note.referenceType == "MOCK_SHIFT") {
            com.saporini.mobile_desktop.pos.shifts.ShiftMock.openFromNote(note.referenceId)
            if (note.referenceId == "MY_SHIFT" && may(Workspace.POS)) {
                center?.requestOpen(note)
                if (navigator?.lastItem !== com.saporini.mobile_desktop.pos.ui.PosScreen) navigator?.push(com.saporini.mobile_desktop.pos.ui.PosScreen)
            }
            return@opener
        }
        when (targetOf(note, user)) {
            NoteTarget.POS -> if (may(Workspace.POS)) {
                center?.requestOpen(note)
                if (navigator?.lastItem !== com.saporini.mobile_desktop.pos.ui.PosScreen) navigator?.push(com.saporini.mobile_desktop.pos.ui.PosScreen)
            }
            NoteTarget.DEVICES, NoteTarget.AUDIT_LOG -> if (may(Workspace.ADMIN)) {
                if (targetOf(note, user) == NoteTarget.DEVICES) {
                    NotificationJump.adminSection = "DEVICES"
                    NotificationJump.deviceId = note.referenceId
                } else {
                    NotificationJump.adminSection = "AUDIT_LOGS"
                    NotificationJump.auditPerson = note.personName
                }
                if (navigator?.lastItem !== com.saporini.mobile_desktop.admin.ui.AdminScreen) navigator?.push(com.saporini.mobile_desktop.admin.ui.AdminScreen)
            }
            NoteTarget.REQUESTS -> {
                NotificationJump.requestId = note.referenceId
                if (navigator?.lastItem !== com.saporini.mobile_desktop.platform.ui.RestaurantRequestsScreen) {
                    navigator?.push(com.saporini.mobile_desktop.platform.ui.RestaurantRequestsScreen)
                }
            }
            NoteTarget.MY_PROBLEMS -> {
                NotificationJump.myProblem = note.referenceId
                openProfileOn(navigator, "PROBLEMS")
            }
            NoteTarget.NONE -> Unit
        }
    }
}
