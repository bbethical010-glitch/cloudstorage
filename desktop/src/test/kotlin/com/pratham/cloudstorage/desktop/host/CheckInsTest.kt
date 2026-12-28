package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.desktop.ControlService
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.TestSecret
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckInsTest {
    @get:Rule val temporary = TemporaryFolder()

    /** The app looks all the time whether a check-in is due, and after a day of silence one is. */
    @Test fun `sharing again is one check-in, also when another one is due`() {
        ControlService().use { service -> ComputerData.open(temporary.root.toPath().resolve("Enablit")) { TestSecret() }.use { data ->
            var later = 0L; val lock = Any()
            val checkIns = CheckIns(data, service.url, "1.0.0", ComputerSystem("macos", "macOS", "15"), { System.currentTimeMillis() + synchronized(lock) { later } }) { true }
            com.pratham.cloudstorage.SetupAgreement(data.settings).answerAdult()
            runBlocking {
                checkIns.checkInAtStart()
                val looking = List(3) { launch(Dispatchers.IO) { while (isActive) checkIns.checkInIfDue() } }
                repeat(150) { round ->
                    checkIns.forget(); val before = service.sent.size
                    synchronized(lock) { later += 24 * 3_600_000 }; checkIns.checkInIfDue()
                    assertEquals(before, service.sent.size, "Round $round: nothing is sent while the record is deleted")
                    checkIns.startAgain(); checkIns.checkInIfDue()
                    assertEquals(listOf("/v1/node/checkin"), service.sent.drop(before).map { it.path }, "Round $round")
                }
                looking.forEach { it.cancelAndJoin() }
            }
        } }
    }
}
