package com.saporini.mobile_desktop.notifications

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationKindTest {

    private fun notification(referenceType: String?, eventCode: String = "") =
        StaffNotification("n-1", eventCode, "Title", "Message", referenceType, null, null, read = false)

    @Test fun picksTheKindFromTheEventCodeAsTheServerDoes() {
        assertEquals(NoteKind.KITCHEN, notification("ORDER", "ORDER_READY").noteKind)
        assertEquals(NoteKind.PAYMENTS, notification("ORDER", "ORDER_CLOSED_UNPAID").noteKind)
        assertEquals(NoteKind.PAYMENTS, notification("ORDER", "ORDER_CHANGED_BY_OTHER").noteKind)
        assertEquals(NoteKind.TABLES, notification("TABLE", "TABLE_SEATING_OVER_LIMIT").noteKind)
        assertEquals(NoteKind.TABLES, notification("RESERVATION", "SPECIAL_CASE_ACTION").noteKind)
        assertEquals(NoteKind.BOOKINGS, notification("RESERVATION", "RESERVATION_REVIEW").noteKind)
        assertEquals(NoteKind.SECURITY, notification("USER", "SECURITY_ACCOUNT_LOCKED").noteKind)
        assertEquals(NoteKind.REQUESTS, notification("PLATFORM_REQUEST", "REQUEST_ASSIGNED").noteKind)
        assertEquals(NoteKind.DEVICES, notification("DEVICE", "DEVICE_CONNECT_REQUEST").noteKind)
        assertEquals(NoteKind.OTHER, notification(null, "INVENTORY_LOW").noteKind)
    }

    @Test fun eachKindOpensWhereItBelongs() {
        assertEquals(NoteTarget.POS, targetOf(notification("RESERVATION", "RESERVATION_REVIEW"), null))
        assertEquals(NoteTarget.POS, targetOf(notification("ORDER", "ORDER_READY"), null))
        assertEquals(NoteTarget.POS, targetOf(notification("TABLE", "TABLE_SEATING_OVER_LIMIT"), null))
        assertEquals(NoteTarget.DEVICES, targetOf(notification("DEVICE", "SECURITY_TILL_PAUSED"), null))
        assertEquals(NoteTarget.AUDIT_LOG, targetOf(notification("USER", "SECURITY_ACCOUNT_LOCKED"), null))
        assertEquals(NoteTarget.MY_PROBLEMS, targetOf(notification("PLATFORM_REQUEST", "REQUEST_SOLVED"), null))
        assertEquals(NoteTarget.NONE, targetOf(notification(null, "SOMETHING"), null))
    }

    @Test fun queuedNotificationsCannotBeMarkedReadUntilDelivery() {
        val queued = notification("ORDER").copy(markReadAllowed = false)
        val delivered = notification("ORDER").copy(markReadAllowed = true)
        val alreadyRead = delivered.copy(read = true)

        assertEquals(false, queued.canMarkRead)
        assertEquals(true, delivered.canMarkRead)
        assertEquals(false, alreadyRead.canMarkRead)
    }
}
