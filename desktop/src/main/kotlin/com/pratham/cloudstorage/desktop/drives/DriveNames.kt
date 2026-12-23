package com.pratham.cloudstorage.desktop.drives

import java.text.Normalizer
import java.util.Locale

/** Which file names a drive can hold, and which of the things on it are the operating system's own. */
object DriveNames {
    val onWindows: Boolean = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    private val onMac: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)

    private val DEVICES = setOf("CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$") +
        listOf("COM", "LPT").flatMap { port -> (('0'..'9') + listOf('\u00B9', '\u00B2', '\u00B3')).map { "$port$it" } }
    private const val FORBIDDEN = "<>:\"|?*\\/"

    /**
     * Whether Windows can hold and open [name]. A device name such as `CON` or `nul.txt` opens the device, `a:b` writes a
     * hidden stream of `a`, and a last dot or space is silently dropped, so that `.trash ` would reach `.trash`.
     */
    fun windowsHolds(name: String): Boolean =
        name.isNotEmpty() && name.length <= 255 && name.none { it < ' ' || it in FORBIDDEN } && name.last() != '.' && name.last() != ' ' &&
            name.substringBefore('.').trimEnd(' ').uppercase(Locale.ROOT) !in DEVICES

    /** Whether this computer can be asked about [name] at all. Asking Windows about `CON` opens the console. */
    fun canLookUp(name: String, windows: Boolean = onWindows): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\u0000' !in name && (!windows || windowsHolds(name))

    /**
     * Whether a new file may be called [name] on a drive with this [fileSystem]. macOS happily writes `CON.txt` or `a:b`
     * to a FAT32, exFAT or NTFS drive, which no Windows computer can then open: people carry these drives between both.
     */
    fun canCreate(name: String, fileSystem: String, windows: Boolean = onWindows): Boolean =
        canLookUp(name, windows) && name.none { it.isISOControl() } && name.toByteArray().size <= 765 && name.length <= 255 &&
            (!sharedWithWindows(fileSystem) || windowsHolds(name))

    private fun sharedWithWindows(fileSystem: String) = listOf("FAT", "NTFS", "msdos").any { fileSystem.contains(it, ignoreCase = true) }

    /** The spelling this computer lists names in: macOS keeps `é` as one letter or as two, and treats both as one name. */
    fun normal(name: String): String = if (onMac) Normalizer.normalize(name, Normalizer.Form.NFC) else name

    private val SYSTEM = setOf(".trashes", ".spotlight-v100", ".fseventsd", ".temporaryitems", ".documentrevisions-v100",
        "system volume information", "\$recycle.bin", "recycler")

    /** Folders macOS and Windows keep at the top of every drive. They hold deleted files and search indexes, and are never put online. */
    fun isSystemFolder(name: String): Boolean = name.lowercase(Locale.ROOT) in SYSTEM

    /** Files the operating systems leave in folders people open. They stay with their folder but are not listed. */
    fun isClutter(name: String): Boolean = name.lowercase(Locale.ROOT) in setOf(".ds_store", "thumbs.db", "desktop.ini")

    /** On FAT32 and exFAT macOS keeps a file's extra details in a second file, `._name`, that moves and goes with it. */
    fun companionOf(name: String): String? = if (name.startsWith("._") && name.length > 2) name.substring(2) else null
}
