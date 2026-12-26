package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.DragData
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.onExternalDrag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.ui_v2.components.weather.LocalReduceMotion
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.desktop.AppReopenedListener
import java.net.URI
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/** The window and what the system wants to know about it. Closing it leaves the cloud running, with its small cloud in the menu bar. */
private class TheWindow : WindowSide {
    var open by mutableStateOf(true)
    var running by mutableStateOf(true)
    var frame: Frame? = null
    lateinit var model: AppModel
    override val canHide: Boolean = isTraySupported

    fun show() { open = true; frame?.run { if (extendedState and Frame.ICONIFIED != 0) extendedState = Frame.NORMAL; isVisible = true; toFront() } }
    override fun hide() { open = false }
    val tray = TrayState()
    override val inFront get() = open && frame?.isActive == true
    override val onScreen get() = open && frame?.let { it.extendedState and Frame.ICONIFIED == 0 } == true
    override val asParent get() = frame
    override fun tell(title: String, line: String) { if (canHide) tray.sendNotification(Notification(title, line)) }
    /** Everything ends cleanly first: the window goes at once, the rest takes a moment. */
    override fun end() {
        if (ending) return
        ending = true; open = false
        thread(name = "quit") { model.shutDown(); SwingUtilities.invokeLater { running = false } }
    }
    private var ending = false

    override fun copy(text: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    override fun pickFiles(done: (List<Path>) -> Unit) {
        val dialog = FileDialog(frame, "Add files", FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
        done(dialog.files.map { it.toPath() })
    }
    override fun pickFolder(done: (Path?) -> Unit) {
        if (ThisComputer.mac) {
            System.setProperty("apple.awt.fileDialogForDirectories", "true")
            try {
                val dialog = FileDialog(frame, "Pick a folder", FileDialog.LOAD).apply { isVisible = true }
                done(dialog.file?.let { Paths.get(dialog.directory, it) })
            } finally { System.setProperty("apple.awt.fileDialogForDirectories", "false") }
        } else {
            val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Pick a folder" }
            done(if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toPath() else null)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun runEnablit(atLogin: Boolean) {
    System.setProperty("apple.awt.application.name", "Enablit")
    System.setProperty("apple.awt.enableTemplateImages", "true")
    // What the shared node code has to say goes into the log that a report carries.
    NodeLog.sink = NodeLog.Sink { level, tag, message, error ->
        if (level >= NodeLog.Level.WARN) DebugEventLogger.log("$tag: $message" + (error?.let { " (${it::class.simpleName})" } ?: ""))
    }
    val window = TheWindow()
    // Before anything can fail, so that a failure can still be reported.
    val model = AppModel(AppMode.current(), window)
    window.model = model
    window.open = !(atLogin && isTraySupported)
    val lessMotion = mutableStateOf(false)
    val trouble = LastCatch(window, model)
    Thread.setDefaultUncaughtExceptionHandler { _, failure -> trouble.happened(failure) }
    // Logging out or a "kill" gives no other sign. It is quick when the cloud is off already.
    Runtime.getRuntime().addShutdownHook(thread(start = false) { model.shutDown() })
    listenToSystem(window, model)
    thread(isDaemon = true, name = "motion") { while (true) { val less = ThisComputer.wantsLessMotion(); SwingUtilities.invokeLater { lessMotion.value = less }; Thread.sleep(60_000) } }

    application {
        LaunchedEffect(Unit) { model.open(atLogin) }
        LaunchedEffect(window.running) { if (!window.running) exitApplication() }
        val view = model.view
        if (window.canHide) Tray(icon = remember { SmallCloud() }, state = window.tray, tooltip = "Enablit", onAction = window::show) {
            when (view.phase) {
                Phase.ON -> {
                    Item("Your cloud is on", enabled = false, onClick = {}); Separator()
                    Item("Copy link", onClick = model::copyLink); Item("Show code", onClick = { window.show(); model.ask(Ask.Code) })
                }
                Phase.OFF -> { Item(if (view.stage is Stage.Waking) "Waking up…" else "Your cloud is off", enabled = false, onClick = {}); Separator()
                    if (view.stage is Stage.Waking) Item("Stop", onClick = { model.turnOff() }) else if (view.update?.needed != true) Item("Turn on", onClick = { window.show(); model.turnOn() }) }
                else -> Unit
            }
            if ((view.phase == Phase.ON || view.phase == Phase.OFF) && view.drive.canRemove && view.driveHere) Item("Safely remove", onClick = { window.show(); model.removeDrive() })
            if (view.phase == Phase.ON || view.phase == Phase.OFF) Separator()
            Item("Open Enablit", onClick = window::show)
            if (view.phase == Phase.ON) Item("Turn off", onClick = { window.show(); model.turnOff() })
            Item("Report a problem", onClick = { window.show(); model.reportByHand() })
            Item("Quit", onClick = { if (view.moving.isNotEmpty()) window.show(); model.quit() })
        }
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides trouble) { key(trouble.window) { Window(onCloseRequest = model::closeWindow, visible = window.open, title = "Enablit", state = rememberWindowState(size = DpSize(1080.dp, 700.dp)), icon = remember { SmallCloud(color = true) }) {
            window.frame = this.window
            LaunchedEffect(Unit) {
                this@Window.window.minimumSize = Dimension(1000, 640)
                // Without it Windows shows Java's own icon in the title bar and the taskbar.
                AppModel::class.java.getResource("/enablit-icon.png")?.let { this@Window.window.iconImage = ImageIO.read(it) }
            }
            val dark = isDark(view.look)
            LaunchedEffect(dark) { ThisComputer.dress(dark) }
            var over by remember { mutableStateOf(false) }
            CompositionLocalProvider(LocalReduceMotion provides lessMotion.value) {
                Box(Modifier.fillMaxSize().onExternalDrag(enabled = view.takesFiles, onDragStart = { over = true }, onDragExit = { over = false }, onDrop = { drop ->
                    over = false
                    (drop.dragData as? DragData.FilesList)?.readFiles()?.map { Paths.get(URI(it)) }?.let(model::addFiles)
                })) {
                    EnablitApp(view, model)
                    if (over) EnablitDesktopTheme(view.look) { Box(Modifier.fillMaxSize().border(6.dp, GraphiteTheme.colors.secondary)) }
                }
            }
        } } }
    }
}

/**
 * What nothing else caught. Compose's own answer is a box with the technical text that blocks the window. Here the person
 * can report it: in a new window, since the old one may no longer draw, or, when that fails too, in a plain box.
 */
@OptIn(ExperimentalComposeUiApi::class)
private class LastCatch(private val side: TheWindow, private val model: AppModel) : WindowExceptionHandlerFactory {
    /** Changes when the window has to be made again. */
    var window by mutableStateOf(0); private set
    private var last = 0L; private var close = 0; private var asked = false
    /** One broken window can fail many times before the new one is there. Those are one failure. */
    private var given: java.awt.Window? = null

    override fun exceptionHandler(window: java.awt.Window) = WindowExceptionHandler { failure ->
        if (window === given) DebugEventLogger.failure("APP_CRASH_AGAIN", failure) else { given = window; happened(failure, inWindow = true) }
    }

    fun happened(failure: Throwable, inWindow: Boolean = false) {
        DebugEventLogger.failure("APP_CRASH", failure)
        val problem = AppProblem("Something went wrong", "CRASH ${failure::class.simpleName}", ProblemKind.CRASH, System.currentTimeMillis())
        // The window may be hidden or gone: then the next start asks.
        model.crashed(problem)
        SwingUtilities.invokeLater {
            val now = System.nanoTime()
            if (inWindow) { close = if (now - last < 10_000_000_000) close + 1 else 1; last = now }
            if (inWindow && close > 2) lastWord(problem)
            else { model.view.toast = Toast(problem.title, problem); if (inWindow) { model.view.ask = null; window++ } }
        }
    }

    private fun lastWord(problem: AppProblem) {
        if (asked) return
        asked = true
        val report = "Report and quit"
        val answer = JOptionPane.showOptionDialog(null, "Enablit can’t show its window. Your files are fine.", "Enablit", JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null, arrayOf(report, "Quit"), report)
        model.dismissed(problem)
        if (answer == 0) thread(name = "report") { model.reportNow(problem); SwingUtilities.invokeLater(side::end) } else side.end()
    }
}

private fun listenToSystem(window: TheWindow, model: AppModel) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    // Quit from the app's menu, Cmd+Q, and logging out.
    if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) desktop.setQuitHandler { _, answer ->
        if (model.view.phase == Phase.ON && model.view.moving.isNotEmpty()) { answer.cancelQuit(); window.show(); model.quit() }
        else thread(name = "quit") { model.shutDown(); answer.performQuit() }
    }
    if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) desktop.addAppEventListener(AppReopenedListener { window.show() })
}

/** A cloud. In the Mac's menu bar the system colours it. */
private class SmallCloud(private val color: Boolean = !ThisComputer.mac) : Painter() {
    private val shape: Shape = PathParser().parsePathString("M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z").toPath()
    override val intrinsicSize = Size(22f, 22f)
    override fun DrawScope.onDraw() = scale(size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
        drawPath(shape, if (color) Color.White else Color.Black)
        if (color) drawPath(shape, Color(0xFF222629), style = Stroke(2f))
    }
}
