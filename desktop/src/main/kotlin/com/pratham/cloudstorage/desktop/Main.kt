package com.pratham.cloudstorage.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.drives.Drives
import com.pratham.cloudstorage.desktop.drives.diffDrives
import com.pratham.cloudstorage.desktop.secrets.KeyCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// Graphite dark tokens (ui_v2 GraphiteTokens), enough for the spike window.
private val Bg = Color(0xFF151719)
private val Surface = Color(0xFF222629)
private val Border = Color(0xFF343A3D)
private val TextMain = Color(0xFFE9EAE7)
private val Text2 = Color(0xFF89918E)
private val Red = Color(0xFFF06457)
private val Yellow = Color(0xFFE9BE4C)

fun main(args: Array<String>) {
    // `Enablit --probe`: the headless DT0 check, run on the installed app's own runtime (CI and testers).
    val probeOut = args.firstOrNull { it.startsWith("--probe-out=") }?.removePrefix("--probe-out=")?.let { java.io.File(it) }
    if ("--probe" in args || probeOut != null) kotlin.system.exitProcess(runProbe(probeOut))
    // The same check in two halves, with time in between to try the key from another computer account (CI only).
    args.firstOrNull { it.startsWith("--key-keep=") }?.let { println(KeyCheck.keep(java.io.File(it.substringAfter('='))).take(6)); return }
    args.firstOrNull { it.startsWith("--key-drop=") }?.let { KeyCheck.drop(java.io.File(it.substringAfter('='))); return }
    spikeApp()
}

private fun spikeApp() = application {
    Window(onCloseRequest = ::exitApplication, title = "Enablit (desktop spike)", state = rememberWindowState(size = DpSize(760.dp, 620.dp))) {
        SpikeScreen()
    }
}

@Composable
private fun SpikeScreen() {
    var drives by remember { mutableStateOf<List<DriveInfo>>(emptyList()) }
    val events = remember { mutableStateListOf<String>() }
    var keyResult by remember { mutableStateOf<KeyCheck.Result?>(null) }
    var keyRunning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lister = remember { Drives.forThisOs() }

    // Plug-in and eject, by polling every 2 s and comparing drive identities.
    LaunchedEffect(Unit) {
        var first = true
        while (true) {
            val now = withContext(Dispatchers.IO) { runCatching { lister.list() }.getOrDefault(drives) }
            if (!first) {
                val changes = diffDrives(drives, now)
                val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                changes.pluggedIn.forEach { events.add(0, "$time  Plugged in: ${it.name} (${it.fileSystem})") }
                changes.removed.forEach { events.add(0, "$time  Removed: ${it.name}") }
            }
            first = false
            drives = now
            delay(2_000)
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Enablit for computers", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text("DT0 spike: the drives this computer can keep online, and a test of the secure key store.", color = Text2, fontSize = 13.sp)

        Section("Drives (${drives.size})") {
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(drives, key = { it.id + it.mountPoint }) { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (d.external) "EXTERNAL" else "INTERNAL", color = if (d.external) Yellow else Text2, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Column(Modifier.weight(1f)) {
                            Text(d.name, color = TextMain, fontSize = 14.sp)
                            Text(
                                "${d.mountPoint} · ${d.fileSystem}${d.bus?.let { " · $it" } ?: ""} · ${gb(d.freeBytes)} free of ${gb(d.totalBytes)}" +
                                    (d.maxFileBytes?.let { " · files under 4 GB only" } ?: ""),
                                color = Text2, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }

        Section("Plug in or eject a drive") {
            if (events.isEmpty()) Text("Nothing yet. Plug in a pen drive or SD card.", color = Text2, fontSize = 12.sp)
            events.take(6).forEach { Text(it, color = TextMain, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }

        Section("Secure key store") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        keyRunning = true
                        scope.launch {
                            keyResult = withContext(Dispatchers.IO) { KeyCheck.run() }
                            keyRunning = false
                        }
                    },
                    enabled = !keyRunning,
                    colors = ButtonDefaults.buttonColors(backgroundColor = Red, contentColor = Bg),
                ) { Text(if (keyRunning) "Testing…" else "Test the key store") }
                keyResult?.let { r ->
                    Text(
                        (if (r.ok) "Works" else "Failed") + " · ${r.millis} ms\n${r.detail}",
                        color = if (r.ok) TextMain else Red, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(8.dp)).border(1.dp, Border, RoundedCornerShape(8.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}
