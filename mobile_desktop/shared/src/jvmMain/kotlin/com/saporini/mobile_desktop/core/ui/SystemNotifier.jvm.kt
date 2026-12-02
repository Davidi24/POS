package com.saporini.mobile_desktop.core.ui

import java.awt.AlphaComposite
import java.awt.Color
import java.awt.KeyboardFocusManager
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.Window
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities

actual object SystemNotifier {
    private var icon: TrayIcon? = null
    @Volatile private var lastClick: (() -> Unit)? = null

    actual fun appInBackground(): Boolean = runCatching {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null
    }.getOrDefault(false)

    actual fun show(title: String, body: String, onClick: () -> Unit) {
        lastClick = onClick
        runCatching {
            val tray = trayIcon() ?: return
            tray.displayMessage(title.take(120), body.take(300), TrayIcon.MessageType.INFO)
        }
    }

    actual fun floorSound() {
        runCatching { Toolkit.getDefaultToolkit().beep() }
    }

    // One icon in the system tray, added the first time something is shown; a click on it (or on its message) brings the
    // app's window forward and opens the last notification shown.
    private fun trayIcon(): TrayIcon? {
        icon?.let { return it }
        if (!SystemTray.isSupported()) return null
        val created = TrayIcon(dot(), "Saporini POS").apply {
            isImageAutoSize = true
            addActionListener { clicked() }
        }
        SystemTray.getSystemTray().add(created)
        icon = created
        return created
    }

    private fun clicked() {
        SwingUtilities.invokeLater {
            Window.getWindows().firstOrNull { it.isShowing }?.let { window ->
                (window as? java.awt.Frame)?.let { if (it.state == java.awt.Frame.ICONIFIED) it.state = java.awt.Frame.NORMAL }
                window.toFront()
                window.requestFocus()
            }
            lastClick?.invoke()
            lastClick = null
        }
    }

    // A small green dot, the app's colour (no picture file needed).
    private fun dot(): BufferedImage {
        val size = 32
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.composite = AlphaComposite.Src
        g.color = Color(0x4F, 0x79, 0x42)
        g.fillOval(2, 2, size - 4, size - 4)
        g.color = Color.WHITE
        g.fillOval(11, 11, 10, 10)
        g.dispose()
        return image
    }
}
