package com.pratham.cloudstorage.desktop

import com.pratham.cloudstorage.desktop.app.ThisComputer
import com.pratham.cloudstorage.desktop.app.runEnablit
import com.pratham.cloudstorage.desktop.secrets.KeyCheck

fun main(args: Array<String>) {
    // `Enablit --probe`: the headless check, run on the installed app's own runtime (CI and testers).
    val probeOut = args.firstOrNull { it.startsWith("--probe-out=") }?.removePrefix("--probe-out=")?.let { java.io.File(it) }
    if ("--probe" in args || probeOut != null) kotlin.system.exitProcess(runProbe(probeOut))
    // The same check in two halves, with time in between to try the key from another computer account (CI only).
    args.firstOrNull { it.startsWith("--key-keep=") }?.let { println(KeyCheck.keep(java.io.File(it.substringAfter('='))).take(6)); return }
    args.firstOrNull { it.startsWith("--key-drop=") }?.let { KeyCheck.drop(java.io.File(it.substringAfter('='))); return }
    // Trying the packaged app without touching this computer's Enablit: see AppMode.
    args.firstOrNull { it.startsWith("--practice=") }?.let { System.setProperty("enablit.practice", it.substringAfter('=')) }
    runEnablit(atLogin = ThisComputer.AT_LOGIN in args)
}
