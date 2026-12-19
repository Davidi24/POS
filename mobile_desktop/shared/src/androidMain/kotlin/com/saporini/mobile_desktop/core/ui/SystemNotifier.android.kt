package com.saporini.mobile_desktop.core.ui

import android.media.AudioManager
import android.media.ToneGenerator

// Phones and tablets: pushes come from the server (once Firebase is connected), so no pop-up of our own here.
actual object SystemNotifier {
    actual fun appInBackground(): Boolean = false

    actual fun show(title: String, body: String, onClick: () -> Unit) = Unit

    actual fun floorSound() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
        }
    }
}
