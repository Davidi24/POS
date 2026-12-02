package com.saporini.mobile_desktop.core.ui

/**
 * The device's own way of telling (step 6, decided 2026-11-30): on a computer the system's pop-up when the app isn't in
 * front (a click brings the app forward and opens what it's about), and a short sound for floor notifications. Phones get
 * push notifications from the server instead.
 */
expect object SystemNotifier {
    /** Whether the app's window isn't the one in front (so an in-app pop-up wouldn't be seen). */
    fun appInBackground(): Boolean

    /** The system's pop-up; [onClick] runs when it's clicked (on the main thread). */
    fun show(title: String, body: String, onClick: () -> Unit)

    /** A short sound for a floor notification (food ready…). */
    fun floorSound()
}
