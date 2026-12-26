package com.pratham.cloudstorage.desktop.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.desktop.drives.Media
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.Closeable
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

/**
 * Plays one film or song. Two programs hand over its pictures and its sound ([Media]); the sound sets the pace and the
 * pictures follow it. Going to another place starts both again from there. [also] is closed with it.
 */
class Player(private val path: Path, private val also: Closeable? = null) : Closeable {
    val facts = Media.facts(path)
    /** What to look at now. Null for a song, and until the first one is there. */
    var picture by mutableStateOf<ImageBitmap?>(null); private set
    /** Where it is, in seconds. */
    var at by mutableStateOf(0.0); private set
    var playing by mutableStateOf(false); private set
    /** The programs stopped before the end: the file is damaged, or its drive is gone. */
    var broken by mutableStateOf(false); private set
    private var turn: Turn? = null
    private var closed = false

    @Synchronized fun play() { if (closed || playing) return; if (ended()) from(0.0); playing = true; (turn ?: Turn(at).also { turn = it; it.begin() }).go(true) }
    @Synchronized fun pause() { playing = false; turn?.go(false) }
    /** Goes to [seconds], and shows the picture there also when it isn't playing. */
    @Synchronized fun seek(seconds: Double) { if (!closed) { from(seconds.coerceIn(0.0, facts.seconds)); Turn(at).also { turn = it; it.begin(); it.go(playing) } } }
    private fun from(seconds: Double) { turn?.close(); turn = null; at = seconds; broken = false }
    private fun ended() = turn?.done == true
    @Synchronized override fun close() { closed = true; playing = false; turn?.close(); turn = null; also?.close() }

    @Synchronized private fun over(which: Turn, failed: Boolean) {
        if (turn !== which) return
        playing = false; which.done = true
        if (failed) { broken = true; DebugEventLogger.log("PLAYER_BROKEN picture=${facts.picture} sound=${facts.sound}") } else if (facts.seconds > 0) at = facts.seconds
    }

    /** One run from [start] to the end, or until someone goes elsewhere. */
    private inner class Turn(val start: Double) {
        @Volatile private var open = true
        @Volatile var done = false
        private val size = if (facts.picture) Media.inside(facts.width, facts.height, 1280, 800) else 0 to 0
        private val pictures = if (facts.picture) Media.pictures(path, start, size.first, size.second, RATE) else null
        private val sound = if (facts.sound) Media.sound(path, start) else null
        private val line: SourceDataLine? = if (sound == null) null else try {
            AudioSystem.getSourceDataLine(AudioFormat(Media.RATE.toFloat(), 16, 2, true, false)).apply { open(format, Media.RATE * 4 / 5) }
        } catch (failure: LineUnavailableException) { DebugEventLogger.failure("PLAYER_SOUND", failure); null }
        catch (failure: IllegalArgumentException) { DebugEventLogger.failure("PLAYER_SOUND", failure); null } // A computer without any sound.

        // Without sound, or after its end, the computer's clock sets the pace.
        private var counted = 0.0; private var since = 0L; private var going = false; private var heard = line != null
        @Synchronized private fun now(): Double = start + if (heard) line!!.longFramePosition / Media.RATE.toDouble() else counted + if (going) (System.nanoTime() - since) / 1e9 else 0.0
        @Synchronized private fun soundOver() { if (heard) { counted = now() - start; since = System.nanoTime(); heard = false } }
        @Synchronized fun go(on: Boolean) {
            if (going == on || !open) return
            if (!on) counted = if (heard) counted else now() - start
            going = on; since = System.nanoTime()
            if (on) line?.start() else line?.stop()
        }

        fun begin() {
            val hearing = line?.let { thread(isDaemon = true, name = "player-sound") { hear(it) } }
            thread(isDaemon = true, name = "player") {
                val shown = try { if (pictures != null) see() else null } catch (failure: Exception) { if (open) DebugEventLogger.failure("PLAYER", failure); 0 }
                hearing?.join()
                val ends = pictures ?: sound
                if (open) over(this, failed = shown == 0 && start < facts.seconds - 1 || ends?.wentWell() == false || !Files.isReadable(path))
            }
        }

        private fun hear(line: SourceDataLine) {
            val part = ByteArray(9_600)
            try {
                while (open) {
                    val got = sound!!.out.readNBytes(part, 0, part.size); val whole = got - got % 4
                    // Stops here while it is paused: the line takes no more than it can hold.
                    var given = 0; while (open && given < whole) given += line.write(part, given, whole - given).also { if (it == 0) Thread.sleep(20) }
                    if (!facts.picture && open) at = now()
                    if (got < part.size) break
                }
                if (open) line.drain()
            } catch (failure: IOException) { if (open) DebugEventLogger.failure("PLAYER_SOUND", failure) }
            soundOver()
        }
        /** Shows one picture after the other when its time has come, and leaves out those that come too late. */
        private fun see(): Int {
            val (width, height) = size; val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            // The window may still be drawing the last one, so it is not written over.
            val kept = List(3) { Bitmap() }; val dots = ByteArray(width * height * 4); var count = 0
            while (open) {
                if (pictures!!.out.readNBytes(dots, 0, dots.size) < dots.size) break
                val time = start + count.toDouble() / RATE
                if (count > 0) while (open) { val early = time - now(); if (early <= 0) break; Thread.sleep((early * 1000).toLong().coerceIn(1, 20)) }
                if (!open) break
                if (count == 0 || now() - time < .15) {
                    val next = kept[count % kept.size]; next.installPixels(info, dots, width * 4); picture = next.asComposeImageBitmap()
                    at = time
                }
                count++
            }
            return count
        }

        fun close() {
            open = false; pictures?.close(); sound?.close()
            line?.run { stop(); flush(); close() }
        }
    }
    private companion object { const val RATE = 30 }
}
