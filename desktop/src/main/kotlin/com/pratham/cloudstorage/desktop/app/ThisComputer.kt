package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.DebugEventLogger
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import com.sun.jna.platform.win32.WinReg
import com.sun.jna.ptr.IntByReference
import java.awt.Desktop
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The few things the app asks of the system itself. Nothing here belongs on the window's thread. */
object ThisComputer {
    val mac = System.getProperty("os.name").orEmpty().startsWith("Mac")
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    /** Any network that can lead somewhere. False is certain; true only means that it is worth trying. */
    fun hasNetwork(): Boolean = try {
        NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { net ->
            net.isUp && !net.isLoopback && net.inetAddresses.asSequence().any { !it.isLinkLocalAddress && !it.isLoopbackAddress && (it is Inet4Address || !it.isSiteLocalAddress) }
        }
    } catch (unknown: Exception) { DebugEventLogger.failure("ASK_NETWORK", unknown); true }

    /** The owner may have moved it on Windows, for example to another disk. A Mac's is always in the same place. */
    fun downloads(): Path {
        if (windows) try { return Paths.get(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Downloads)) }
            catch (failure: Exception) { DebugEventLogger.failure("ASK_DOWNLOADS", failure) } catch (failure: LinkageError) { DebugEventLogger.failure("ASK_DOWNLOADS", failure) }
        return Paths.get(System.getProperty("user.home"), "Downloads")
    }

    fun open(file: Path) = Desktop.getDesktop().open(file.toFile())
    fun browse(address: String) = Desktop.getDesktop().browse(URI(address))

    fun show(file: Path) {
        when {
            mac -> ProcessBuilder("/usr/bin/open", "-R", file.toString()).start()
            // The comma is part of the option; Explorer answers 1 even when it worked.
            windows -> ProcessBuilder("explorer.exe", "/select,", file.toString()).start()
            else -> Desktop.getDesktop().open(file.parent.toFile())
        }
    }

    /** Where the owner gives back a permission they refused. */
    fun openPrivacySettings() =
        if (mac) browse("x-apple.systempreferences:com.apple.preference.security?Privacy_FilesAndFolders") else browse("ms-settings:privacy-broadfilesystemaccess")

    fun wantsLessMotion(): Boolean = try {
        when {
            mac -> ProcessBuilder("/usr/bin/defaults", "read", "com.apple.universalaccess", "reduceMotion").redirectErrorStream(true).start().let { asked ->
                val answer = String(asked.inputStream.readBytes()).trim()
                asked.waitFor(3, TimeUnit.SECONDS) && answer == "1"
            }
            windows -> IntByReference(1).let { User32.it.SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, it, 0) && it.value == 0 }
            else -> false
        }
    } catch (failure: Exception) { DebugEventLogger.failure("ASK_REDUCE_MOTION", failure); false }

    // ---- Start with my computer ----

    private const val LABEL = "com.pratham.cloudstorage.desktop"
    private const val RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    const val AT_LOGIN = "--at-login"

    /** [program]: the installed app's own launcher. */
    fun startAtLogin(on: Boolean, program: String) {
        if (mac) {
            val file = Paths.get(System.getProperty("user.home"), "Library", "LaunchAgents", "$LABEL.plist")
            if (!on) { Files.deleteIfExists(file); return }
            Files.createDirectories(file.parent)
            fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            Files.write(file, """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>Label</key><string>$LABEL</string>
<key>ProgramArguments</key><array><string>${xml(program)}</string><string>$AT_LOGIN</string></array>
<key>RunAtLoad</key><true/>
<key>ProcessType</key><string>Interactive</string>
</dict></plist>
""".toByteArray())
        } else if (windows) {
            if (on) Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN, "Enablit", "\"$program\" $AT_LOGIN")
            else if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN, "Enablit")) Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN, "Enablit")
        } else throw IOException("Not on this system")
    }

    // ---- Keep my computer awake ----

    private var caffeinate: Process? = null
    /** Windows ends the wish with the thread that made it, so one thread makes and ends it. */
    private val awakeThread: ExecutorService by lazy { Executors.newSingleThreadExecutor { Thread(it, "keep-awake").apply { isDaemon = true } } }

    /** The screen may still go dark, and closing a laptop's lid still puts it to sleep. */
    @Synchronized fun stayAwake(on: Boolean) {
        if (mac) {
            if (on && caffeinate?.isAlive != true) caffeinate = ProcessBuilder("/usr/bin/caffeinate", "-i", "-w", ProcessHandle.current().pid().toString()).start()
            if (!on) { caffeinate?.destroy(); caffeinate = null }
        } else if (windows) awakeThread.submit { Kernel32.it.SetThreadExecutionState(if (on) ES_CONTINUOUS or ES_SYSTEM_REQUIRED else ES_CONTINUOUS) }.get()
    }

    private const val SPI_GETCLIENTAREAANIMATION = 0x1042
    private const val ES_CONTINUOUS = 0x80000000.toInt()
    private const val ES_SYSTEM_REQUIRED = 0x00000001

    /** The Mac's title bar and menus, light or dark with the app. Windows does its own. */
    fun dress(dark: Boolean) {
        if (!mac) return
        try {
            val objc = NativeLibrary.getInstance("objc"); val send = objc.getFunction("objc_msgSend")
            fun kind(name: String) = objc.getFunction("objc_getClass").invokePointer(arrayOf(name))
            fun say(name: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
            val name = send.invokePointer(arrayOf(kind("NSString"), say("stringWithUTF8String:"), if (dark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua"))
            val look = send.invokePointer(arrayOf(kind("NSAppearance"), say("appearanceNamed:"), name))
            val app = send.invokePointer(arrayOf(kind("NSApplication"), say("sharedApplication")))
            // Only the Mac's own first thread may change it.
            send.invokeVoid(arrayOf(app, say("performSelectorOnMainThread:withObject:waitUntilDone:"), say("setAppearance:"), look, 0.toByte()))
        } catch (failure: LinkageError) { DebugEventLogger.failure("TITLE_BAR", failure) }
    }

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun SystemParametersInfoW(action: Int, param: Int, value: IntByReference, flags: Int): Boolean
        companion object { val it: User32 by lazy { Native.load("user32", User32::class.java) } }
    }
    @Suppress("FunctionName")
    private interface Kernel32 : Library {
        fun SetThreadExecutionState(flags: Int): Int
        companion object { val it: Kernel32 by lazy { Native.load("kernel32", Kernel32::class.java) } }
    }
}
