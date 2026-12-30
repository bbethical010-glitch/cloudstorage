package com.pratham.cloudstorage

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/** Using other devices in the app, against clouds that answer over HTTP. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OtherDevicesModelTest {
    @get:Rule val temporary = TemporaryFolder()
    private val clouds = FakeClouds()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val laptop = clouds.device("A").apply { files["notes.txt"] = "from the laptop".toByteArray(); files["Photos/a.jpg"] = ByteArray(10); folders += "Photos" }
    private val phone = clouds.device("B").apply { files["notes.txt"] = "from the phone!".toByteArray() }

    /** Not a secret, but it shows that what is kept isn't the token itself and belongs to one device. */
    private object Reversed : TokenSeal {
        override fun seal(token: String, about: String) = "$about|$token".reversed()
        override fun open(sealed: String, about: String) = sealed.reversed().takeIf { it.startsWith("$about|") }?.removePrefix("$about|")
    }
    private val storeFolder by lazy { temporary.newFolder("store") }
    private val cache by lazy { temporary.newFolder("cache") }
    private val tracker = TransferTracker()
    private val store by lazy { OtherDeviceStore(storeFolder, Reversed) }
    private val model by lazy { OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { clouds.address }, notices = AtomicLong(),
        open = { relay, id, token -> OtherCloud(relay, id, token, patienceMs = 0, pollMs = 20) }) }
    private val now get() = model.state.value

    @After fun tidy() { scope.cancel(); clouds.close() }

    private fun waitFor(what: String, ready: (OtherDevicesState) -> Boolean): OtherDevicesState {
        repeat(400) { now.let { if (ready(it)) return it }; Thread.sleep(25) }
        throw AssertionError("Never happened: $what. It is ${now.copy(place = null)}")
    }
    private fun names() = now.files?.folder?.entries?.map { it.document.name }
    private fun entry(name: String) = now.files!!.folder!!.entries.first { it.document.name == name }.document
    private fun add(device: FakeClouds.Device, name: String, kind: OtherDevice.Kind = OtherDevice.Kind.COMPUTER) {
        model.found(device.id.lowercase(), kind)
        waitFor("the sign-in page") { it.signIn?.online == true }
        model.signIn(" owner ", "right password", name)
        waitFor("its files") { it.signIn == null && it.current?.nodeId == device.id && it.files?.folder != null && it.current?.storage != null }
    }

    @Test fun aFoundDeviceIsSignedInToOnceAndOpensByItselfAfterThat() {
        model.found(laptop.id, OtherDevice.Kind.COMPUTER)
        waitFor("the sign-in page") { it.signIn?.online == true }.signIn!!.let { assertEquals("Laptop", it.name); assertFalse(it.known) }
        model.signIn("owner", "wrong password", "Laptop")
        waitFor("the refusal") { it.signIn?.problem != null }.signIn!!.let { assertEquals("That username or password isn't right", it.problem!!.title); assertFalse(it.working) }
        assertTrue("nothing is kept of a sign-in that failed", store.all().isEmpty())
        model.signIn("owner", "right password", "My laptop")
        val open = waitFor("its files") { it.files?.folder != null && it.current?.storage != null }
        assertEquals(listOf("Photos", "notes.txt"), names())
        assertEquals(DeviceRow(laptop.id, "My laptop", OtherDevice.Kind.COMPUTER, "Drive A", true, laptop.permissions.toSet(), "owner"), open.current)
        val kept = File(storeFolder, "other-devices-v1.json").readText()
        assertFalse(kept.contains("token-1")); assertFalse(kept.contains("right password"))

        model.choose(null)
        assertNull(waitFor("this phone again") { it.current == null }.files)
        model.found(laptop.id, OtherDevice.Kind.COMPUTER)
        assertNull(waitFor("the laptop without a sign-in") { it.current != null }.signIn)

        // After the app was closed: the same device from the file, and its sign-in still works.
        val again = OtherDevicesModel(scope, OtherDeviceStore(storeFolder, Reversed), cache, DeviceTransfers(tracker, scope), { "http://127.0.0.1:1" }, notices = AtomicLong(),
            open = { relay, id, token -> OtherCloud(relay, id, token, patienceMs = 0) })
        again.choose(laptop.id)
        repeat(400) { if (again.state.value.files?.folder == null) Thread.sleep(25) }
        assertEquals(2, again.state.value.files?.folder?.entries?.size)
    }

    @Test fun aServiceThatDoesntAnswerIsNotWaitedForAndSaidSo() {
        add(laptop, "Laptop")
        val silent = java.net.ServerSocket(0) // Takes the call and says nothing.
        val again = OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { clouds.address }, notices = AtomicLong(), open = { _, id, token -> OtherCloud("http://127.0.0.1:${silent.localPort}", id, token, patienceMs = 0) })
        try {
            val from = System.nanoTime(); again.look()
            repeat(600) { if (!again.state.value.devices.single().unsure) Thread.sleep(25) }
            again.state.value.devices.single().let { assertTrue(it.unsure); assertNull(it.online) }
            assertTrue("${(System.nanoTime() - from) / 1_000_000} ms", System.nanoTime() - from < 14_000_000_000)
        } finally { silent.close() }
    }

    @Test fun aDeviceOnThisWifiIsMetAndComparedOnce() {
        val radio = object : WifiRadio {
            var heard: ((String, Map<String, ByteArray?>, java.net.InetAddress, Int) -> Unit)? = null
            override fun announce(name: String, port: Int, fields: Map<String, String>) = Unit
            override fun silence() = Unit
            override fun listen(heard: (String, Map<String, ByteArray?>, java.net.InetAddress, Int) -> Unit, left: (String) -> Unit) { this.heard = heard }
            override fun stopListening() { heard = null }
        }
        val signer = NodeSigner(object : NodeKeyVault {
            private val key = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair().let { NodeKey(it.public.encoded, it.private) }
            override fun getOrCreate() = key
            override fun delete() = Unit
        })
        val other = signer.identity().nodeId
        val door = WifiDoor(signer, java.net.URI(clouds.address).port)
        val settings = RuntimeEnvironment.getApplication().getSharedPreferences("wifi_test", 0).asKeyValueStore()
        val wifi = SameWifi(radio, OtherDevice.Kind.PHONE, { signer }) { null }
        val here = OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { clouds.address }, notices = AtomicLong(), wifi = wifi, settings = settings)
        val watching = scope.launch { here.watchWifi() }
        try {
            here.lookAround(true)
            repeat(200) { if (radio.heard == null) Thread.sleep(20) }
            wifi.neighbours.heard(other, OtherDevice.Kind.COMPUTER, java.net.InetAddress.getByName("127.0.0.1"), door.port)
            repeat(200) { if (here.state.value.near.isEmpty()) Thread.sleep(20) }
            here.state.value.near.single().let { assertEquals(other, it.nodeId); assertFalse(it.signedIn); assertNull(it.known) }
            here.meet(other)
            repeat(200) { if (here.state.value.signIn == null) Thread.sleep(20) }
            assertEquals(WifiIdentity.code(other), here.state.value.signIn!!.code)
            here.leaveSignIn()
            here.setFindable(true); repeat(200) { if (!here.state.value.findable) Thread.sleep(20) }
            assertTrue(here.state.value.findable && settings.getBoolean(SameWifi.SETTING, false))
        } finally { watching.cancel(); door.close(); wifi.close() }
    }

    @Test fun twoDevicesWithTheSamePathStayApart() = runBlocking {
        add(laptop, "Laptop"); val first = now.place!!; val notes = entry("notes.txt")
        add(phone, "Old phone", OtherDevice.Kind.PHONE); val second = now.place!!; val others = entry("notes.txt")
        assertEquals(notes.id, others.id); assertNotEquals(first.key, second.key)
        fun text(place: FilesPlace, document: NativeDocument) = runBlocking { File(place.file(RuntimeEnvironment.getApplication(), document).path!!).readText() }
        assertEquals("from the laptop", text(first, notes)); assertEquals("from the phone!", text(second, others))
        assertEquals("from the laptop", text(first, notes))
        assertTrue("one place's address doesn't lead to the other", first.media(notes).second["X-Node-Id"] != second.media(others).second["X-Node-Id"])
        // Each keeps the folder that was open.
        model.choose(laptop.id); waitFor("the laptop") { it.current?.nodeId == laptop.id }
        model.navigate(CanonicalStoragePath.parse("Photos")); waitFor("Photos") { it.files?.folder?.path?.relative == "Photos" }
        model.choose(phone.id); waitFor("the phone") { it.current?.nodeId == phone.id }; assertEquals("", now.files!!.path.relative)
        model.choose(laptop.id); waitFor("the laptop again") { it.current?.nodeId == laptop.id }; assertEquals("Photos", now.files!!.path.relative)
        // What was looked at leaves with the device.
        model.remove(phone.id)
        waitFor("one device") { it.devices.size == 1 }
        repeat(100) { if (File(cache, "other-devices").listFiles()!!.size != 1) Thread.sleep(20) }
        assertEquals(1, File(cache, "other-devices").listFiles()!!.size)
        assertEquals(laptop.id, now.current!!.nodeId)
        repeat(100) { if ("POST /api/auth/logout" !in phone.asked) Thread.sleep(20) }
        assertTrue("POST /api/auth/logout" in phone.asked)
    }

    /** Owner report 2026-12-28: the list asked for its covers before the device had said that it makes any, and never again. */
    @Test fun coversComeAlsoWhenTheDeviceSaysLateThatItMakesThem() = runBlocking {
        laptop.pictures = null; model.found(laptop.id, OtherDevice.Kind.COMPUTER); waitFor("the sign-in page") { it.signIn?.online == true }
        model.signIn("owner", "right password", "Laptop"); waitFor("its files") { it.files?.folder != null }
        val place = now.place!!; val context = RuntimeEnvironment.getApplication()
        assertNull(place.picture(context, entry("notes.txt"), 160))
        laptop.pictures = true
        assertEquals("small notes.txt", String(place.picture(context, entry("notes.txt"), 160)!!))
    }

    @Test fun aSignInThatEndedLeadsBackInAndToTheSameFolder() {
        add(laptop, "Laptop")
        model.navigate(CanonicalStoragePath.parse("Photos")); waitFor("Photos") { it.files?.folder?.path?.relative == "Photos" }
        laptop.token = "token-2"
        model.refresh()
        waitFor("the way back in") { it.files?.errorKind == NativeFilesErrorKind.DEVICE_SIGN_IN && it.files?.folder == null }
        assertNull(store.get(laptop.id)!!.sealed); assertNotNull("it is still in the list", now.current)
        model.signInAgain()
        waitFor("the sign-in page") { it.signIn?.online == true }.signIn!!.let { assertTrue(it.known); assertEquals("owner", it.username); assertEquals("Laptop", it.name) }
        model.signIn("owner", "right password", "Laptop")
        waitFor("Photos again") { it.signIn == null && it.files?.folder?.path?.relative == "Photos" }
        assertEquals(1, now.devices.size)
    }

    @Test fun aDeviceIsCalledWhatItsOwnerCallsItUntilRenamedHere() {
        laptop.called = "Maya's Mac"
        add(laptop, "Laptop")
        assertEquals("Maya's Mac", waitFor("its own name") { it.current?.name != "Laptop" }.current!!.name)
        laptop.called = "Studio Mac"; model.refresh()
        waitFor("the new name") { it.current?.name == "Studio Mac" }
        model.rename(laptop.id, "Work"); waitFor("the name given here") { it.current?.name == "Work" }
        laptop.called = "Other"; model.refresh()
        repeat(20) { Thread.sleep(20) }; assertEquals("Work", now.current!!.name)
    }

    @Test fun lookingOnHomeLearnsTheNameWithoutOpeningTheDevice() {
        store.signedIn(laptop.id, "Laptop", OtherDevice.Kind.COMPUTER, clouds.address, OtherCloudSignIn(laptop.token, "owner", 1, laptop.permissions.toSet()), chosen = false)
        laptop.called = "Maya's Mac"
        model.look()
        assertNull(waitFor("its name") { it.devices.singleOrNull()?.name == "Maya's Mac" }.current)
    }

    @Test fun thisPhoneKeepsItsOwnName() {
        val kept = RuntimeEnvironment.getApplication().nodeAuthStore()
        val here = OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { clouds.address }, notices = AtomicLong(), own = kept)
        assertNull(here.state.value.own)
        here.nameThis("  Sam's  phone "); repeat(200) { if (here.state.value.own == null) Thread.sleep(20) }
        assertEquals("Sam's phone", here.state.value.own); assertEquals("Sam's phone", DeviceName.of(kept))
        here.nameThis("   "); assertEquals("Sam's phone", DeviceName.of(kept))
    }

    @Test fun aDeviceThatGoesAwayComesBackByItself() {
        add(laptop, "Laptop")
        val watching = scope.launch { model.watch(everyMs = 40) }
        laptop.online = false
        model.refresh()
        val away = waitFor("it can't be reached") { it.files?.errorKind == NativeFilesErrorKind.DEVICE_OFFLINE && it.current?.online == false }
        assertTrue(away.files!!.error!!.contains("turn its cloud on"))
        laptop.online = true
        waitFor("its files again") { it.files?.folder != null && it.current?.online == true }
        watching.cancel()
    }

    @Test fun changesAreMadeOnTheOtherDeviceAndSaid() {
        add(laptop, "Laptop")
        model.createFolder("New one"); waitFor("the new folder") { names()?.contains("New one") == true && it.notice?.done == true }
        assertTrue("New one" in laptop.folders)
        model.move(entry("notes.txt"), CanonicalStoragePath.parse("New one")); waitFor("it to go") { names()?.contains("notes.txt") == false }
        assertEquals("from the laptop", laptop.files["New one/notes.txt"]!!.decodeToString())
        val before = now.notice!!.id
        model.delete(entry("New one")); waitFor("the folder to go") { names() == listOf("Photos") && (it.notice?.id ?: 0) > before }
        // Trouble names no file on the other device's behalf and says which device it is about.
        laptop.online = false
        model.createFolder("Later"); val said = waitFor("why not") { it.notice?.done == false }.notice!!
        assertNotNull(said.code); assertTrue(said.detail!!.contains("Open Enablit on it"))
        assertFalse("Later" in laptop.folders)
    }

    @Test fun aFileIsSavedWholeOrNotAtAll() {
        add(laptop, "Laptop")
        val target = model.target()!!; val notes = entry("notes.txt")
        class Kept : SavedFile {
            val bytes = ByteArrayOutputStream(); @Volatile var kept = false; @Volatile var dropped = false
            override fun open() = bytes; override fun keep() { kept = true }; override fun drop() { dropped = true }
        }
        fun ended(count: Int) { repeat(400) { if (tracker.snapshot.value.items.count { it.status.terminal } < count) Thread.sleep(25) } }
        val good = Kept(); model.save(target, notes, { good }, "Downloads"); ended(1)
        assertEquals("from the laptop", good.bytes.toString()); assertTrue(good.kept); assertFalse(good.dropped)
        tracker.snapshot.value.items.single().let { assertEquals(TransferStatus.COMPLETED, it.status); assertEquals(TransferSource.OTHER_DEVICE, it.source); assertTrue(it.isDownload) }

        laptop.cut = true
        val half = Kept(); model.save(target, notes, { half }, "Downloads"); ended(2)
        assertFalse(half.kept); assertTrue(half.dropped)
        assertEquals("Couldn't save “notes.txt”", waitFor("that it failed") { it.notice?.done == false }.notice!!.title)

        laptop.cut = false
        val before = now.notice!!.id
        model.save(target, notes, { throw IOException("full") }, "Downloads")
        assertTrue(waitFor("that this phone is the trouble") { (it.notice?.id ?: 0) > before }.notice!!.detail!!.contains("This phone may be full"))
    }

    @Test fun aFileThatIsHereAlreadyIsSavedAgainOnlyAfterAYes() {
        val here = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        class Kept(override val place: String) : SavedFile {
            override fun open() = ByteArrayOutputStream(); override fun keep() { here += place }; override fun drop() = Unit
        }
        val saving = OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { clouds.address }, notices = AtomicLong(),
            saved = SavedFiles(RuntimeEnvironment.getApplication().keyValueStore("saved_test")), stillThere = { place, _ -> place in here },
            open = { relay, id, token -> OtherCloud(relay, id, token, patienceMs = 0, pollMs = 20) })
        add(laptop, "Laptop")
        val target = model.target()!!; val notes = entry("notes.txt").copy(modified = 1_000)
        fun save(document: NativeDocument, place: String) = saving.save(target, document, { Kept(place) }, "Downloads")
        fun until(what: String, ready: () -> Boolean) { repeat(400) { if (ready()) return; Thread.sleep(25) }; throw AssertionError("Never happened: $what") }
        fun asked() = saving.state.value.savedBefore != null

        save(notes, "one"); until("saved") { "one" in here }
        until("the end") { tracker.snapshot.value.items.all { it.status.terminal } }
        save(notes, "two"); until("the question", ::asked)
        saving.saveAgain(false); until("the answer") { !asked() }
        assertFalse("two" in here)
        save(notes, "three"); until("the question", ::asked)
        saving.saveAgain(true); until("saved again") { "three" in here }; until("the answer") { !asked() }
        until("the end") { tracker.snapshot.value.items.all { it.status.terminal } }

        // Changed since, or deleted from this phone: fetched without a question.
        save(notes.copy(modified = 2_000), "four"); until("the newer one") { "four" in here }
        here.clear(); save(notes, "five"); until("fetched again") { "five" in here }
        assertFalse(asked())
    }

    @Test fun anotherAppGetsTheFileUnderItsOwnName() {
        add(laptop, "Laptop")
        var given: Pair<Uri, String>? = null
        model.openElsewhere(entry("notes.txt"), { it.forOtherApps(RuntimeEnvironment.getApplication(), entry("notes.txt")) }) { uri, type -> given = uri to type }
        repeat(200) { if (given == null && now.notice == null) Thread.sleep(25) }
        // The file provider isn't part of this test's app, so a problem is allowed to be the answer; silence is not.
        assertTrue(given != null || now.notice?.code != null)
        waitFor("nothing left on the go") { it.doing == null }
        val large = NativeDocument("film.mkv", "film.mkv", false, 5L * 1024 * 1024 * 1024)
        val before = now.notice?.id ?: 0
        val asked = laptop.asked.size
        model.openElsewhere(large, { it.fetch(large); throw AssertionError() }) { _, _ -> }
        assertTrue(waitFor("too large") { (it.notice?.id ?: 0) > before }.notice!!.detail!!.contains("Save it to this phone"))
        assertFalse("GET /api/file-content" in laptop.asked.drop(asked))
    }

    @Test fun whatWaitedWithAnOldSignInDoesNotEndTheNewOne() {
        add(laptop, "Laptop")
        val target = model.target()!!; val notes = entry("notes.txt")
        // Two that take their time, so the third holds the old sign-in until after the new one was made.
        val gate = java.util.concurrent.CountDownLatch(1); val busy = java.util.concurrent.CountDownLatch(2)
        class Slow(private val wait: Boolean) : SavedFile {
            override fun open(): java.io.OutputStream { if (wait) { busy.countDown(); gate.await() }; return ByteArrayOutputStream() }
            override fun keep() = Unit; override fun drop() = Unit
        }
        repeat(2) { model.save(target, notes, { Slow(true) }, null) }; busy.await()
        model.save(target, notes, { Slow(false) }, null)
        laptop.token = "token-2"
        model.refresh(); waitFor("the way back in") { it.files?.errorKind == NativeFilesErrorKind.DEVICE_SIGN_IN }
        model.signInAgain(); waitFor("the page") { it.signIn?.online == true }
        model.signIn("owner", "right password", "Laptop"); waitFor("the files") { it.signIn == null && it.files?.folder != null }
        gate.countDown()
        repeat(400) { if (tracker.snapshot.value.items.count { it.status == TransferStatus.FAILED } < 3) Thread.sleep(25) }
        assertEquals(3, tracker.snapshot.value.items.count { it.status == TransferStatus.FAILED })
        assertEquals("token-2", store.token(store.get(laptop.id)!!)); assertNotNull(now.files?.folder)
    }

    @Test fun aPhoneThatCantWriteSaysSoAndGoesOn() {
        add(laptop, "Laptop")
        assertTrue(storeFolder.deleteRecursively())
        model.rename(laptop.id, "Other"); assertEquals("Couldn't rename it", waitFor("why not") { it.notice?.done == false }.notice!!.title)
        val before = now.notice!!.id
        model.remove(laptop.id); assertEquals("Couldn't remove it", waitFor("why not") { it.notice!!.id > before }.notice!!.title)
        laptop.token = "token-2"; model.refresh()
        waitFor("still the way back in") { it.files?.errorKind == NativeFilesErrorKind.DEVICE_SIGN_IN }
        assertEquals("Laptop", now.current!!.name)
        model.signInAgain(); waitFor("the page") { it.signIn?.online == true }
        model.signIn("owner", "right password", "Laptop"); assertEquals("This phone couldn't keep the sign-in", waitFor("why not") { it.signIn?.problem != null }.signIn!!.problem!!.title)
        assertTrue(storeFolder.mkdirs())
        model.signIn("owner", "right password", "Laptop"); waitFor("the files") { it.signIn == null && it.files?.folder != null }
    }

    @Test fun anAddressThatCantBeUsedIsAnAnswerAndNotACrash() {
        val odd = OtherDevicesModel(scope, store, cache, DeviceTransfers(tracker, scope), { "http://example.com" }, notices = AtomicLong())
        odd.found(laptop.id, OtherDevice.Kind.COMPUTER)
        repeat(200) { if (odd.state.value.signIn?.problem == null) Thread.sleep(25) }
        assertEquals("DEVICE_SERVICE_DOWN ADDRESS_NOT_USABLE", odd.state.value.signIn!!.problem!!.code)
        odd.signIn("owner", "right password", "Laptop")
        repeat(200) { if (odd.state.value.signIn?.working == true) Thread.sleep(25) }
        assertNotNull(odd.state.value.signIn!!.problem); assertTrue(laptop.asked.isEmpty())
    }

    @Test fun aListThatCantBeReadIsKeptAsideAndASignInOfAnotherDeviceIsUseless() {
        val given = OtherCloudSignIn("secret", "owner", 1, setOf("DOWNLOAD"))
        val a = store.signedIn("A".repeat(64), "One", OtherDevice.Kind.PHONE, "https://one.example", given, chosen = true)
        assertEquals("secret", store.token(a)); assertNull(store.token(a.copy(nodeId = "B".repeat(64)))); assertNull(store.token(a.copy(relay = "https://two.example")))
        assertEquals(listOf(a), OtherDeviceStore(storeFolder, Reversed).all())
        File(storeFolder, "other-devices-v1.json").writeText("[{")
        assertTrue(OtherDeviceStore(storeFolder, Reversed).all().isEmpty())
        assertEquals("[{", File(storeFolder, "other-devices-v1.unreadable").readText())
    }

    @Test fun theCacheOfLookedAtFilesStaysSmall() {
        val root = temporary.newFolder("looked"); val one = File(root, "x").apply { mkdirs() }
        fun file(name: String, at: Long) = File(one, name).apply { writeBytes(ByteArray(100)); setLastModified(at) }
        val old = file("old", 1_000); val middle = file("middle", 2_000); val part = file("coming.part", 500); val new = file("new", 3_000)
        OtherDeviceFiles.trim(root, new, 200)
        assertFalse(old.exists()); assertTrue(middle.exists()); assertTrue(new.exists()); assertTrue(part.exists())
        OtherDeviceFiles.trim(root, new, 50)
        assertFalse(middle.exists()); assertTrue("the one just fetched stays", new.exists())
    }
}
