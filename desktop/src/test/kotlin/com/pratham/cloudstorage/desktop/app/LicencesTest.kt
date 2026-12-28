package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.desktop.host.Version
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whoever's work is in the installer is named in "Made with the work of others". */
class LicencesTest {
    private val text = LicencesTest::class.java.getResource("/licences.txt")!!.readText()
    private val named = mapOf(
        "alpn-api" to "ALPN API", "annotation" to "AndroidX", "collection" to "AndroidX", "animation" to "Compose Multiplatform", "foundation" to "Compose Multiplatform", "material" to "Compose Multiplatform", "runtime" to "Compose Multiplatform",
        "ui-" to "Compose Multiplatform", "desktop" to "Compose Multiplatform", "atomicfu" to "AtomicFU", "pdfbox" to "Apache PDFBox", "fontbox" to "FontBox", "jbig2" to "JBIG2", "commons-logging" to "Logging", "commons-codec" to "Apache Commons Codec", "commons-compress" to "Compress", "commons-io" to "IO", "commons-lang3" to "Lang", "config" to "Typesafe Config",
        "core-3" to "ZXing", "gson" to "Gson", "jansi" to "Jansi", "jmdns" to "JmDNS", "jna" to "Java Native Access", "kotlin-" to "Kotlin", "kotlinx-coroutines" to "kotlinx.coroutines", "kotlinx-datetime" to "kotlinx-datetime", "ktor-" to "Ktor",
        "netty-" to "Netty", "okhttp" to "OkHttp", "okio" to "Okio", "skiko" to "Skia", "slf4j" to "SLF4J", "webrtc-java" to "webrtc-java", "node-core" to "Enablit",
    )

    @Test fun `everything that is bundled is named`() {
        val bundled = System.getProperty("enablit.bundled").split(","); assertTrue(bundled.size > 60, "found only $bundled")
        val missing = bundled.filter { jar -> named.entries.none { (start, name) -> jar.startsWith(start) && name in text } }
        assertTrue(missing.isEmpty(), "Add these to licences.txt, with their licence, and here: $missing")
        for (author in listOf("SelfMadeSystem", "ZacharyCrespin")) assertTrue(author in text, author) // Copied into our own code, so no jar tells.
        for (program in listOf("FFmpeg", "libheif")) assertTrue(program in text, program) // Beside the app, and inside the web page.
        for (title in listOf("GNU LESSER GENERAL PUBLIC LICENSE 3", "APACHE LICENSE 2.0", "MIT LICENSE", "BSD LICENSE", "SIL OPEN FONT LICENSE 1.1", "LUCIDE ICONS")) assertTrue("$title\n\n" in text, title)
    }

    @Test fun `versions are compared as numbers`() {
        fun v(text: String) = Version.of(text)!!
        assertTrue(v("1.10.0") > v("1.9.9")); assertTrue(v("2.0.0") > v("1.99.99999")); assertTrue(v("1.0.0") < v("1.0.1")); assertEquals(v(" 1.2.3 "), v("1.2.3"))
        for (other in listOf(null, "", "from source", "1.2", "0.9.0", "1.2.3.4", "1.2.3-beta", "v1.2.3")) assertNull(Version.of(other), "$other")
    }
}
