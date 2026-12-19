package com.saporini.mobile_desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.saporini.mobile_desktop.core.di.initKoin
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import javax.swing.SwingUtilities

/**
 * How big the app draws on a Linux desktop (2026-11-25, user: "when I plug or unplug the monitor it shows gigantic, I have
 * to start it again"). GNOME on Wayland gives X apps the real pixels and the screen's scale only as Xft/DPI (192 = 2x), and
 * that changes when a monitor is plugged in or out; Java reads a scale only once, at start. So on Linux Java draws 1:1 and
 * the app scales itself, following Xft/DPI as it changes (the desktop's XSETTINGS, with a check of `xrdb` when the screen
 * changes in case they don't say). Elsewhere (Windows, macOS) Java follows each screen by itself and nothing changes.
 */
private object ScreenScale {
    val linux = System.getProperty("os.name", "").lowercase().startsWith("linux")
    val windows = System.getProperty("os.name", "").lowercase().startsWith("windows")

    /** A scale given at launch (`-Dsun.java2d.uiScale=2`, older launchers): used only when the desktop says nothing. */
    private val launchScale = System.getProperty("sun.java2d.uiScale")?.toFloatOrNull()?.takeIf { it > 0f }

    val value = mutableFloatStateOf(1f)

    /** Goes up each time the screens or their scale change (Linux); the window then fits itself again (see `refit`). */
    val changes = mutableIntStateOf(0)

    /** Before anything of AWT starts: Java draws 1:1 on Linux; the app does the scaling. */
    fun prepare() {
        if (linux) System.setProperty("sun.java2d.uiScale", "1")
        // Windows draws with OpenGL: DirectX left the picture 1.5× too big with black bands on a 4K screen at 150% with
        // Intel Arc graphics (2026-11-30). A -Dskiko.renderApi given at launch still wins. Not on ARM Windows, where Skiko
        // has no OpenGL and the app wouldn't open.
        val x64 = System.getProperty("os.arch", "").lowercase() in setOf("amd64", "x86_64")
        if (System.getProperty("os.name", "").lowercase().startsWith("windows") && x64 && System.getProperty("skiko.renderApi") == null) {
            System.setProperty("skiko.renderApi", "OPENGL")
        }
    }

    fun start() {
        if (!linux) return
        val toolkit = Toolkit.getDefaultToolkit()
        value.floatValue = fromDesktop(toolkit) ?: fromXrdb() ?: launchScale ?: 1f
        toolkit.addPropertyChangeListener("gnome.Xft/DPI") {
            SwingUtilities.invokeLater {
                fromDesktop(toolkit)?.let { value.floatValue = it }
                changes.intValue++
            }
        }
        // A monitor plugged in or out changes the screen's size: look again, in case the desktop property didn't move.
        Thread({
            var last = screenSize()
            while (true) {
                Thread.sleep(1_000)
                val now = screenSize()
                if (now != last) {
                    last = now
                    val scale = fromDesktop(toolkit)?.takeIf { it != value.floatValue } ?: fromXrdb()
                    SwingUtilities.invokeLater {
                        if (scale != null) value.floatValue = scale
                        changes.intValue++
                    }
                }
            }
        }, "screen-scale").apply { isDaemon = true }.start()
    }

    private fun screenSize(): String = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.joinToString { it.defaultConfiguration.bounds.toString() }
    }.getOrDefault("")

    private fun fromDesktop(toolkit: Toolkit): Float? =
        (toolkit.getDesktopProperty("gnome.Xft/DPI") as? Int)?.takeIf { it > 0 }?.let { it / 1024f / 96f }?.coerceIn(0.5f, 4f)

    private fun fromXrdb(): Float? = runCatching {
        val process = ProcessBuilder("xrdb", "-query").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor()
        Regex("""Xft\.dpi:\s*([0-9.]+)""").find(text)?.groupValues?.get(1)?.toFloatOrNull()?.let { it / 96f }?.coerceIn(0.5f, 4f)
    }.getOrNull()
}

// One pixel wider and back: makes Compose measure the window again (see the Windows note in main()).
private fun nudgeSize(frame: java.awt.Window) {
    if (!frame.isShowing || (frame as? java.awt.Frame)?.extendedState?.and(java.awt.Frame.MAXIMIZED_BOTH) == java.awt.Frame.MAXIMIZED_BOTH) return
    val size = frame.size
    frame.setSize(size.width + 1, size.height)
    SwingUtilities.invokeLater { frame.setSize(size.width, size.height) }
}

/**
 * Linux, after a monitor is plugged in or out (user, 2026-12-09: "when I disconnect it from the monitor and reconnect it,
 * look how bad it looks; fix this once and forever"): GNOME rescales the window and its title bar (37 px high at 1x, 74 at
 * 2x), and Java and the desktop can end up disagreeing on where the window's inside is, so the app drew bigger than its
 * window, over the title bar and past both sides. Asking for the window's size again makes them agree; a window bigger than
 * its new screen is brought inside it first, and a maximized one is maximized again. Each refit is written to the log.
 */
private fun refit(frame: java.awt.Frame) {
    if (!frame.isShowing) return
    val maximized = java.awt.Frame.MAXIMIZED_BOTH
    println("[screen] refit · scale ${ScreenScale.value.floatValue} · window ${frame.bounds} · insets ${frame.insets} · state ${frame.extendedState}")
    if (frame.extendedState and maximized == maximized) {
        frame.extendedState = java.awt.Frame.NORMAL
        SwingUtilities.invokeLater { frame.extendedState = frame.extendedState or maximized }
        return
    }
    val config = frame.graphicsConfiguration ?: return
    val screen = config.bounds
    val edges = Toolkit.getDefaultToolkit().getScreenInsets(config)
    val room = java.awt.Rectangle(screen.x + edges.left, screen.y + edges.top,
        screen.width - edges.left - edges.right, screen.height - edges.top - edges.bottom)
    val now = frame.bounds
    val width = now.width.coerceAtMost(room.width)
    val height = now.height.coerceAtMost(room.height)
    val x = now.x.coerceIn(room.x, room.x + room.width - width)
    val y = now.y.coerceIn(room.y, room.y + room.height - height)
    frame.setBounds(x, y, width + 1, height)
    SwingUtilities.invokeLater { frame.setBounds(x, y, width, height) }
}

fun main() {
    ScreenScale.prepare()
    initKoin()
    ScreenScale.start()
    val startScale = ScreenScale.value.floatValue
    // Opens at the size of the tablet the POS runs on (user, 2026-11-01), never bigger than the screen. It can still be resized.
    val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    application {
        Window(
            onCloseRequest = ::exitApplication,
            // Keys no text field took: a barcode scanner's quick burst ending with Enter is a scan (user, 2026-11-27).
            onKeyEvent = { event ->
                val awt = event.nativeKeyEvent as? java.awt.event.KeyEvent
                val scanner = com.saporini.mobile_desktop.core.scan.ScanCatcher
                when {
                    awt?.id == java.awt.event.KeyEvent.KEY_TYPED && awt.keyChar != '\n' && awt.keyChar != '\r' -> { scanner.char(awt.keyChar); false }
                    awt?.id == java.awt.event.KeyEvent.KEY_PRESSED && awt.keyCode == java.awt.event.KeyEvent.VK_ENTER -> scanner.enter()
                    else -> false
                }
            },
            title = "mobile_desktop",
            state = rememberWindowState(
                placement = WindowPlacement.Floating,
                position = WindowPosition(Alignment.Center),
                width = minOf(1280f * startScale, screen.width.toFloat()).dp,
                height = minOf(800f * startScale, screen.height.toFloat()).dp
            )
        ) {
            // Windows with display scaling (150% here): right after the window opens, Compose lays the app out for a window
            // about 1.5× too big, cut off on the right and top, until the window's size changes once (2026-11-30). So the
            // app changes it by a pixel and back when it opens, and again when it moves to a screen with another scale.
            if (ScreenScale.windows) {
                val frame = window
                androidx.compose.runtime.LaunchedEffect(frame) {
                    kotlinx.coroutines.delay(400)
                    nudgeSize(frame)
                }
                androidx.compose.runtime.DisposableEffect(frame) {
                    val moved = java.beans.PropertyChangeListener { SwingUtilities.invokeLater { nudgeSize(frame) } }
                    frame.addPropertyChangeListener("graphicsConfiguration", moved)
                    onDispose { frame.removePropertyChangeListener("graphicsConfiguration", moved) }
                }
            }
            // Linux: fit the window again after the screens change, once things settle and once more a little later
            // (GNOME applies a monitor change in steps). Several changes close together wait for the last one.
            if (ScreenScale.linux) {
                val frame = window
                val changes by ScreenScale.changes
                androidx.compose.runtime.LaunchedEffect(frame, changes) {
                    if (changes == 0) return@LaunchedEffect
                    kotlinx.coroutines.delay(700)
                    refit(frame)
                    kotlinx.coroutines.delay(1_800)
                    refit(frame)
                }
                androidx.compose.runtime.DisposableEffect(frame) {
                    val moved = java.beans.PropertyChangeListener { SwingUtilities.invokeLater { ScreenScale.changes.intValue++ } }
                    frame.addPropertyChangeListener("graphicsConfiguration", moved)
                    onDispose { frame.removePropertyChangeListener("graphicsConfiguration", moved) }
                }
            }
            val scale by ScreenScale.value
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale)) {
                App()
            }
        }
    }
}
