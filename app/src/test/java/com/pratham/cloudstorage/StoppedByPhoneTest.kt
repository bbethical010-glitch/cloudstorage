package com.pratham.cloudstorage

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StoppedByPhoneTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
    /** What Android wrote down on the V2025. */
    private val byVivo = "stop com.pratham.cloudstorage due to stop by com.vivo.abe"

    @Before fun cloudOn() { ShadowBuild.setManufacturer("vivo"); prefs.edit().clear().putBoolean("node_was_running", true).commit() }

    private fun stopped(at: Long, description: String = byVivo, reason: Int = 10) =
        shadowOf(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).addApplicationExitInfo(
            ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setProcessName(context.packageName).setPid(1).setReason(reason)
                .setTimestamp(at).setDescription(description).build())

    @Test fun onlyThePhonesBatteryControlCounts() {
        assertTrue(StoppedByPhone.byPhone(10, byVivo))
        // A person in the phone's settings, an update of Enablit, a name that only begins the same, and nothing at all.
        assertFalse(StoppedByPhone.byPhone(10, "stop com.pratham.cloudstorage due to stop by com.android.settings"))
        assertFalse(StoppedByPhone.byPhone(10, "stop com.pratham.cloudstorage due to from pid 4711"))
        assertFalse(StoppedByPhone.byPhone(10, "stop com.pratham.cloudstorage due to installPackageLI"))
        assertFalse(StoppedByPhone.byPhone(10, "stop com.pratham.cloudstorage due to stop by com.vivo.abettor"))
        assertFalse(StoppedByPhone.byPhone(10, null))
        assertFalse(StoppedByPhone.byPhone(4, byVivo))
    }

    @Test fun anOldStopIsNotBroughtUpAfterAnUpdateOfEnablit() {
        stopped(at = 1_000)
        assertNull(StoppedByPhone.find(context, now = 5_000))
        assertNull(StoppedByPhone.find(context, now = 6_000))
    }

    @Test fun aStopAfterTheUpdateIsToldThoughNobodyHadLookedYet() {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).lastUpdateTime = 3_000
        stopped(at = 2_000); stopped(at = 4_000)
        assertEquals("the one before the update stays unsaid", StoppedByPhone.Stop(4_000, again = false), StoppedByPhone.find(context, now = 5_000))
        StoppedByPhone.answered(context)
        assertNull(StoppedByPhone.find(context, now = 6_000))
    }

    @Test fun anOldStopStaysUnsaidAfterAnUpdateWithItsTime() {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).lastUpdateTime = 3_000
        stopped(at = 2_000)
        assertNull(StoppedByPhone.find(context, now = 5_000))
    }

    @Test fun aStopIsToldUntilItIsAnsweredAndOnlyOnce() {
        StoppedByPhone.find(context, now = 1_000)
        stopped(at = 2_000)
        assertEquals(StoppedByPhone.Stop(2_000, again = false), StoppedByPhone.find(context, now = 3_000))
        assertEquals("the app was closed before the person answered", 2_000L, StoppedByPhone.find(context, now = 4_000)?.at)
        StoppedByPhone.answered(context)
        assertNull(StoppedByPhone.find(context, now = 5_000))
        stopped(at = 6_000)
        assertEquals("the next one is news again", 6_000L, StoppedByPhone.find(context, now = 7_000)?.at)
    }

    @Test fun nobodyMissedACloudThatWasOff() {
        StoppedByPhone.find(context, now = 1_000)
        prefs.edit().putBoolean("node_was_running", false).commit()
        stopped(at = 2_000)
        assertNull(StoppedByPhone.find(context, now = 3_000))
        prefs.edit().putBoolean("node_was_running", true).commit()
        assertNull("nor is it told once the cloud is on", StoppedByPhone.find(context, now = 4_000))
    }

    @Test fun sayingThatTheSettingIsMadeEndsItAndALaterStopIsCalledAgain() {
        StoppedByPhone.find(context, now = 1_000)
        stopped(at = 2_000)
        StoppedByPhone.find(context, now = 3_000)
        assertTrue(BackgroundUse.toDo(context))
        BackgroundUse.made(context, now = 4_000)
        assertFalse(BackgroundUse.toDo(context))
        assertNull(StoppedByPhone.find(context, now = 5_000))
        stopped(at = 6_000)
        assertEquals(StoppedByPhone.Stop(6_000, again = true), StoppedByPhone.find(context, now = 7_000))
    }

    @Test @Config(sdk = [29]) fun olderPhonesDontSayWhoStoppedIt() {
        StoppedByPhone.find(context, now = 1_000)
        assertNull(StoppedByPhone.find(context, now = 3_000))
    }

    @Test fun onlyPhonesWhosePageIsKnownAreAskedToSetIt() {
        assertTrue(BackgroundUse.toDo(context))
        ShadowBuild.setManufacturer("iQOO"); ShadowBuild.setBrand("iQOO")
        assertTrue("iQOO phones are vivo's", BackgroundUse.toDo(context))
        ShadowBuild.setManufacturer("Google"); ShadowBuild.setBrand("google")
        assertFalse(BackgroundUse.toDo(context))
        assertEquals("Google", Build.MANUFACTURER)
    }

    @Test fun thePictureHasThePhonesOwnWords() = assertEquals(
        listOf("Background power consumption management", "Restrict background power usage", "Don't restrict background power usage"), BackgroundUse.CHOICES)

    @Test fun theTimeIsSaidTheWayPeopleDo() {
        val zone = ZoneId.of("Asia/Kolkata")
        fun at(day: Int, hour: Int, minute: Int) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()
        fun said(day: Int, hour: Int, minute: Int) = StoppedByPhone.whenItWas(context, at(day, hour, minute), at(27, 9, 12), zone)
        // Wherever this runs: the day and the time have to be those of the same place.
        val here = TimeZone.getDefault()
        try {
            listOf("UTC", "Asia/Kolkata", "America/Los_Angeles").forEach { place ->
                TimeZone.setDefault(TimeZone.getTimeZone(place))
                assertEquals(place, "at 1:01 AM", said(27, 1, 1))
                assertEquals(place, "yesterday at 11:58 PM", said(26, 23, 58))
                assertEquals(place, "on December 24 at 1:01 AM", said(24, 1, 1))
            }
        } finally { TimeZone.setDefault(here) }
    }
}
