package com.pratham.cloudstorage.desktop.drives

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.imageio.IIOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * iPhone photos (HEIC), videos and songs, which Java can't read. FFmpeg does it, and macOS itself for photos on a Mac.
 * Always as programs of their own: a file can come from anyone who may add files, and one that is made to break a decoder
 * ends that program and not the cloud. They may open only the one file they are given, and only as the kinds named here,
 * so a playlist that calls itself a film can't make them read another file or call an address.
 */
object Media {
    /** What one of these files holds. A picture's width and height are as it is seen, turned the right way up. */
    data class Facts(val seconds: Double, val width: Int, val height: Int, val sound: Boolean) { val picture get() = width > 0 && height > 0 }

    private val mac = System.getProperty("os.name").startsWith("Mac")
    private val folder: Path? = System.getProperty("compose.application.resources.dir")?.let { Path.of(it, "media") }
    private val ffmpeg = program("ffmpeg")
    private val ffprobe = program("ffprobe")
    private val sips = Path.of("/usr/bin/sips").takeIf { mac && Files.isExecutable(it) }
    private fun program(name: String): Path? = folder?.resolve(if (mac) name else "$name.exe")?.takeIf(Files::isRegularFile)?.also {
        // Copying the app can lose this mark.
        if (!Files.isExecutable(it)) it.toFile().setExecutable(true)
    }

    private val PHOTOS = setOf("image/heic", "image/heif", "image/avif")
    private val BRANDS = setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1", "avif", "avis")
    fun isPhoto(name: String): Boolean = FileTypes.of(name) in PHOTOS && (sips != null || ffmpeg != null)
    /** By what is in the file: phones also send such photos under a name that ends in .jpg. */
    fun isPhoto(start: ByteArray): Boolean = start.size >= 12 && String(start, 4, 4, Charsets.ISO_8859_1) == "ftyp" && String(start, 8, 4, Charsets.ISO_8859_1) in BRANDS
    fun isFilm(name: String): Boolean = ffmpeg != null && ffprobe != null && FileTypes.of(name)?.startsWith("video/") == true
    fun isSong(name: String): Boolean = ffmpeg != null && ffprobe != null && FileTypes.of(name)?.let { it.startsWith("audio/") && it != "audio/midi" } == true

    /** The photo the right way up, its longer side at most [most] dots. */
    fun photo(path: Path, most: Int): BufferedImage {
        if (sips == null) return Pictures.read("a.jpg", ran(path, tools(path) + listOf("-filter_complex", within(most)) + jpeg(2)).inputStream(), most)
        // What it says about its size comes first. macOS writes only into a file, which is gone again at once.
        val said = String(ran(path, listOf("$sips", "-g", "pixelWidth", "-g", "pixelHeight", "$path")))
        val sides = Regex("pixel(?:Width|Height): (\\d+)").findAll(said).map { it.groupValues[1].toLong() }.toList()
        if (sides.size != 2 || sides.any { it <= 0 } || sides[0] * sides[1] > MOST_PIXELS) throw IIOException("No such picture")
        val made = Files.createTempFile("enablit", ".jpg")
        try {
            ran(path, listOf("$sips", "-s", "format", "jpeg", "-s", "formatOptions", "92", "-Z", "${min(most.toLong(), sides.max())}", "$path", "--out", "$made"))
            return Files.newInputStream(made).use { Pictures.read("a.jpg", it, most) }
        } finally { Files.deleteIfExists(made) }
    }

    /** A picture from a film as a JPEG: from a moment after its start, which is often black. */
    fun still(path: Path, most: Int): ByteArray {
        // One that is over before that has nothing there, which ffmpeg may call a failure.
        val later = try { frame(path, 1.0, most) } catch (none: IIOException) { ByteArray(0) }
        return if (later.isNotEmpty()) later else cover(path, most)
    }
    /** The first picture there is, as a JPEG: of a song that is the cover inside it. */
    fun cover(path: Path, most: Int): ByteArray = frame(path, 0.0, most).also { if (it.isEmpty()) throw IIOException("No picture in it") }
    private fun frame(path: Path, from: Double, most: Int) = ran(path, tools(path, from) + listOf("-an", "-sn", "-dn", "-vf", within(most)) + jpeg(4))

    fun facts(path: Path): Facts {
        val said = ran(path, listOf("$ffprobe", "-v", "error") + ONLY + listOf("-of", "json", "-show_entries",
            "format=duration:stream=codec_type,width,height,sample_aspect_ratio,duration:stream_disposition=attached_pic:stream_side_data=rotation", "-i", "file:$path"))
        val all = runCatching { JsonParser.parseString(String(said)).asJsonObject }.getOrElse { throw IIOException("Not a film") }
        val streams = all.getAsJsonArray("streams")?.map { it.asJsonObject }.orEmpty()
        fun JsonObject.text(name: String) = get(name)?.takeIf { it.isJsonPrimitive }?.asString
        // A song's cover counts as a film with one picture.
        val film = streams.firstOrNull { it.text("codec_type") == "video" && it.getAsJsonObject("disposition")?.text("attached_pic") != "1" }
        val sound = streams.any { it.text("codec_type") == "audio" }
        if (film == null && !sound) throw IIOException("Nothing to play in it")
        val shape = film?.text("sample_aspect_ratio")?.split(':')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 && it.all { n -> n > 0 } }?.let { it[0] / it[1] }?.coerceIn(.1, 10.0) ?: 1.0
        var width = film?.text("width")?.toIntOrNull()?.let { (it * shape).roundToInt() } ?: 0; var height = film?.text("height")?.toIntOrNull() ?: 0
        if (width.toLong() * height > MOST_PIXELS) throw IIOException("Too large")
        val turned = film?.getAsJsonArray("side_data_list")?.firstNotNullOfOrNull { it.asJsonObject.text("rotation")?.toDoubleOrNull() } ?: 0.0
        if ((turned / 90).roundToInt() % 2 != 0) { val was = width; width = height; height = was }
        val seconds = (listOf(all.getAsJsonObject("format")) + streams).firstNotNullOfOrNull { it?.text("duration")?.toDoubleOrNull()?.takeIf { long -> long.isFinite() && long > 0 } }
        return Facts(seconds ?: 0.0, width, height, sound)
    }

    /** The film's pictures from [from] seconds on, [perSecond] of them for each second, each [width] by [height] dots of four bytes (blue, green, red, nothing). */
    fun pictures(path: Path, from: Double, width: Int, height: Int, perSecond: Int): Running =
        start(path, tools(path, from) + listOf("-map", "0:v:0", "-vf", "fps=$perSecond,scale=$width:$height,setsar=1", "-pix_fmt", "bgr0", "-f", "rawvideo", "pipe:1"))
    /** Its sound: two channels of 16 bits, [RATE] times a second. */
    fun sound(path: Path, from: Double): Running = start(path, tools(path, from) + listOf("-map", "0:a:0", "-ac", "2", "-ar", "$RATE", "-f", "s16le", "pipe:1"))
    const val RATE = 48_000

    private val ONLY = listOf("-protocol_whitelist", "file,pipe", "-format_whitelist",
        "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,mpeg,mpegts,asf,flv,mp3,aac,wav,flac,ogg,aiff,amr")
    private fun tools(path: Path, from: Double = 0.0) = listOf("${ffmpeg ?: throw IOException("Nothing here to read it with")}", "-nostdin", "-hide_banner", "-v", "error") + ONLY +
        (if (from > 0) listOf("-ss", "%.3f".format(Locale.US, from)) else emptyList()) + listOf("-i", "file:$path")
    private fun within(most: Int) = "scale='min($most,iw)':'min($most,ih)':force_original_aspect_ratio=decrease"
    private fun jpeg(quality: Int) = listOf("-frames:v", "1", "-c:v", "mjpeg", "-pix_fmt", "yuvj420p", "-q:v", "$quality", "-f", "image2pipe", "pipe:1")

    /** One of the programs at work on a file. */
    class Running internal constructor(internal val path: Path, private val program: Process) : Closeable {
        val out: InputStream get() = program.inputStream
        internal fun ended(): Boolean = program.waitFor(2, TimeUnit.SECONDS)
        internal fun wentWell(): Boolean = ended() && program.exitValue() == 0
        override fun close() { program.destroyForcibly(); runCatching { program.inputStream.close() }; running -= this }
    }
    private val running: MutableSet<Running> = Collections.synchronizedSet(HashSet())

    private fun start(path: Path, command: List<String>): Running {
        val program = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        program.outputStream.close()
        return Running(path, program).also { running += it }
    }

    /** What it said. A file it can't read is an [IIOException]; one it has too much trouble with counts as such. */
    private fun ran(path: Path, command: List<String>): ByteArray = start(path, command).use { program ->
        val late = CompletableFuture.runAsync(program::close, CompletableFuture.delayedExecutor(WITHIN_S, TimeUnit.SECONDS))
        val said = try { program.out.readNBytes(MOST_SAID) } catch (_: IOException) { ByteArray(0) } finally { late.cancel(false) }
        // Gone with its drive says nothing about the file.
        if (!program.wentWell()) { if (Files.isReadable(path)) throw IIOException("Not readable") else throw IOException("Not there any more") }
        said
    }

    /** Ends what is being read below [root], so that the drive can be taken out. */
    fun letGo(root: Path) {
        val there = synchronized(running) { running.filter { it.path.startsWith(root) } }
        there.forEach(Running::close); there.forEach { it.ended() }
    }

    private const val MOST_PIXELS = 250_000_000L
    private const val MOST_SAID = 40 * 1024 * 1024
    private const val WITHIN_S = 15L
    /** The size [width] by [height] takes inside a box, in even numbers. */
    fun inside(width: Int, height: Int, boxWidth: Int, boxHeight: Int): Pair<Int, Int> {
        val scale = minOf(1.0, boxWidth.toDouble() / width, boxHeight.toDouble() / height)
        return max(2, (width * scale / 2).roundToInt() * 2) to max(2, (height * scale / 2).roundToInt() * 2)
    }
}
