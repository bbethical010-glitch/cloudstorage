package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.WifiNotice
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The real search, between two of them on this computer, over the network it is in: only with `ENABLIT_TEST_WIFI=1`, as most build machines have none. */
class ComputerRadioTest {
    @Test fun `one computer hears another, what it says, and when it leaves`() {
        assumeTrue(System.getenv("ENABLIT_TEST_WIFI") == "1"); assertTrue(ComputerRadio.privateNetworks().isNotEmpty())
        val one = ComputerRadio(); val other = ComputerRadio(); val from = System.nanoTime(); fun at(what: String) = println("$what ${(System.nanoTime() - from) / 1_000_000} ms")
        val heard = ConcurrentHashMap<String, Pair<Map<String, ByteArray?>, Int>>(); val left = CopyOnWriteArrayList<String>()
        fun until(what: String, done: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!done()) { check(System.nanoTime() < end) { "Waited for $what; heard ${heard.keys}" }; Thread.sleep(20) } }
        val name = "Enablit T${System.nanoTime() % 1000}"
        try {
            other.listen({ called, fields, _, port -> heard[called] = fields to port }, { left += it }); at("listening")
            one.announce(name, 45_678, mapOf("id" to "ab", "kind" to "computer")); at("announced")
            until("the notice") { heard.containsKey(name) }; at("heard")
            val (fields, port) = heard.getValue(name); assertEquals(45_678, port); assertEquals("computer", String(fields["kind"]!!)); assertEquals(setOf("id", "kind"), fields.keys)
            one.silence(); at("silent"); until("the goodbye") { name in left }; at("left")
            heard.clear(); one.announce(name, 45_679, mapOf("id" to "ab")); until("it again") { heard[name]?.second == 45_679 }; at("again")
        } finally { one.silence(); other.stopListening() }
        assertEquals("_enablit._tcp", WifiNotice.SERVICE)
    }
}
