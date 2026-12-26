package com.pratham.cloudstorage.desktop.app

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How numbers and times are said. Sizes count in thousands, as drives are sold and Finder shows them. */
object Words {
    fun size(bytes: Long): String {
        if (bytes < 1000) return if (bytes == 1L) "1 byte" else "$bytes bytes"
        var value = bytes.toDouble(); var unit = -1
        while (value >= 999.5 && unit < 4) { value /= 1000; unit++ }
        val number = if (value >= 10 || unit == 0) String.format(Locale.US, "%.0f", value) else String.format(Locale.US, "%.1f", value).removeSuffix(".0")
        return "$number ${listOf("KB", "MB", "GB", "TB", "PB")[unit]}"
    }

    /** How far a film or song is: 0:07, 12:30, 1:02:03. */
    fun clock(seconds: Double): String = seconds.toLong().let { if (it < 3600) String.format(Locale.US, "%d:%02d", it / 60, it % 60) else String.format(Locale.US, "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) }

    fun files(count: Int): String = if (count == 1) "1 file" else String.format(Locale.US, "%,d files", count)

    fun day(at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate(); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", Locale.US))
        }
    }

    fun time(at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
        day(at, now, zone).let { if (it == "Today") Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")) else it }

    /** "62 MB of 140 MB". A folder is packed on the way, so its size isn't known. */
    fun sizeOf(done: Long, all: Long): String = if (all < 0) size(done) else "${size(done)} of ${size(all)}"

    fun clock(at: Long, zone: ZoneId = ZoneId.systemDefault()): String = Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

    /** "2 minutes left"; nothing until there is a speed to go by. */
    fun left(bytes: Long, perSecond: Long): String {
        if (perSecond <= 0 || bytes < 0) return ""
        val seconds = bytes / perSecond
        return when {
            seconds < 10 -> "a few seconds left"
            seconds < 60 -> "less than a minute left"
            seconds < 90 * 60 -> ((seconds + 30) / 60).let { if (it == 1L) "1 minute left" else "$it minutes left" }
            else -> "about ${(seconds + 1800) / 3600} hours left"
        }
    }

    /** All that moves, in one line: "12 files · 3 minutes left · 4 MB/s". The time only when every size is known. */
    fun moving(rows: List<Moving>, files: Int): String {
        val speed = rows.sumOf { it.speed }
        val time = if (rows.any { it.toGo == null }) "" else left(rows.sumOf { it.toGo ?: 0 }, rows.sumOf { it.pace })
        return listOf(files(files) + if (time.isEmpty()) " left" else "", time, if (speed > 0) "${size(speed)}/s" else "").filter { it.isNotEmpty() }.joinToString(" · ")
    }

    fun until(at: Long, now: Long = System.currentTimeMillis()): String {
        val hours = ((at - now).coerceAtLeast(0) + 3_599_999) / 3_600_000
        return when {
            hours <= 1 -> "Less than an hour left"
            hours < 48 -> "$hours hours left"
            else -> "${(hours + 12) / 24} days left"
        }
    }
}
