package com.pratham.cloudstorage

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceNameTest {
    @Test fun aNameIsReadableAndShort() {
        assertEquals("Maya's phone", DeviceName.clean("  Maya's \n\t phone "))
        assertNull(DeviceName.clean(" \u0000\u202E ")); assertNull(DeviceName.clean("")); assertNull(DeviceName.clean(null))
        assertEquals("txt.photo", DeviceName.clean("\u202Etxt.photo"))
        assertEquals("👩‍💻 at work", DeviceName.clean("👩‍💻 at work"))
        assertEquals(40, DeviceName.clean("x".repeat(500))!!.length)
        assertEquals("x".repeat(39), DeviceName.clean("x".repeat(39) + "😀"))
        assertEquals("मेरा फ़ोन", DeviceName.clean("मेरा फ़ोन"))
    }

    @Test fun itIsKept() {
        val store = MemoryStore()
        assertNull(DeviceName.of(store))
        assertTrue(DeviceName.set(store, " Office Mac ")); assertEquals("Office Mac", DeviceName.of(store))
        store.failCommit = true; assertFalse(DeviceName.set(store, "Other"))
    }

    private object Plain : TokenSeal { override fun seal(token: String, about: String) = token; override fun open(sealed: String, about: String) = sealed }
    private val folder = Files.createTempDirectory("devices").toFile()
    private val a = "A".repeat(64); private val b = "B".repeat(64); private val c = "C".repeat(64)
    private fun OtherDeviceStore.add(id: String, name: String, chosen: Boolean) = signedIn(id, name, OtherDevice.Kind.PHONE, "https://relay.example", OtherCloudSignIn("t", "maya", 1, emptySet()), chosen)
    private fun said(name: String?) = OtherCloudDrive("Drive", 1, 1, true, name)
    private fun OtherDeviceStore.names() = all().map { it.name }

    @Test fun aDevicesOwnNameShowsUntilThePersonHereChoseAnother() {
        val store = OtherDeviceStore(folder, Plain)
        store.add(a, "Maya's device", chosen = false); store.add(b, "Work", chosen = true)
        store.heard(a, said(null)); store.heard(b, said("Office Mac"))
        assertEquals(listOf("Maya's device", "Work"), store.names())
        store.heard(a, said("Maya's phone")); assertEquals("Maya's phone", store.get(a)!!.name)
        store.heard(a, said("Holiday phone")); assertEquals("Holiday phone", store.get(a)!!.name)
        store.name(a, "Sis"); store.heard(a, said("Maya's phone")); assertEquals("Sis", store.get(a)!!.name)
        store.add(a, "Sis", chosen = false); store.heard(a, said("Maya's phone"))
        assertEquals(listOf("Sis", "Work"), OtherDeviceStore(folder, Plain).names(), "signing in again keeps the choice, also after a restart")
    }

    @Test fun twoDevicesWithOneNameStayApart() {
        val store = OtherDeviceStore(folder, Plain)
        store.add(a, "Phone", false); store.add(b, "Phone 2", false)
        store.heard(a, said("Pixel")); store.heard(b, said("pixel")); store.heard(b, said("pixel"))
        assertEquals(listOf("Pixel", "pixel 2"), store.names())
    }

    @Test fun devicesKeptByAnEarlierAppLearnTheirNameUnlessSomeoneTypedOne() {
        fun kept(id: String, name: String) = """{"nodeId":"$id","name":"$name","kind":"PHONE","relay":"https://relay.example","username":"maya","sealed":"t","permissions":[]}"""
        folder.resolve("other-devices-v1.json").writeText("[${kept(a, "Sam’s device")},${kept(b, "Laptop 2")},${kept(c, "Mum")}]")
        val store = OtherDeviceStore(folder, Plain)
        listOf(a, b, c).forEach { store.heard(it, said("Name of ${it.first()}")) }
        assertEquals(listOf("Name of A", "Name of B", "Mum"), store.names())
    }
}
