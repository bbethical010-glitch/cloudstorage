package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.ui_v2.tour.Mission
import com.pratham.cloudstorage.ui_v2.tour.MissionTour
import com.pratham.cloudstorage.ui_v2.tour.TourStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionTourTest {
    private fun event(action: AuditAction, at: Long = 10, status: AuditStatus = AuditStatus.SUCCESS) =
        AuditEvent(actor = "alice", action = action, path = "a.txt", sizeBytes = null, durationMs = null, status = status, timestamp = at)

    @Test fun newInstallStartsActiveAndOldTourFinishersGetTheOffer() {
        assertEquals(TourStatus.Active, MissionTour.initial(null, emptySet(), 0, finishedOldTour = false).status)
        assertEquals(TourStatus.Offer, MissionTour.initial(null, emptySet(), 0, finishedOldTour = true).status)
        // A stored choice wins over the old flag.
        assertEquals(TourStatus.Closed, MissionTour.initial(TourStatus.Closed, emptySet(), 0, finishedOldTour = false).status)
    }

    @Test fun missionsTickOnlyOnRealEvents() {
        var s = MissionTour.initial(null, emptySet(), 0, false)
        s = MissionTour.observe(s, cloudRunning = false, events = emptyList())
        assertTrue(s.done.isEmpty())
        s = MissionTour.observe(s, cloudRunning = true, events = emptyList())
        assertEquals(setOf(Mission.TurnOn), s.done)
        s = MissionTour.observe(s, true, listOf(event(AuditAction.LOGIN_FAILURE), event(AuditAction.FILE_UPLOAD, status = AuditStatus.FAILURE)))
        assertEquals(setOf(Mission.TurnOn), s.done) // a failed sign-in or upload is not a mission
        s = MissionTour.observe(s, true, listOf(event(AuditAction.LOGIN_SUCCESS), event(AuditAction.FILE_UPLOAD)))
        assertEquals(setOf(Mission.TurnOn, Mission.OpenOnLaptop, Mission.SendFile), s.done)
        assertEquals(Mission.ShareSomething, s.next)
        assertEquals(TourStatus.Active, s.status)
        s = MissionTour.observe(s, true, listOf(event(AuditAction.SHARE_CREATED)))
        assertEquals(TourStatus.Finished, s.status)
    }

    @Test fun missionsNeverUntick() {
        var s = MissionTour.observe(MissionTour.initial(null, emptySet(), 0, false), true, emptyList())
        s = MissionTour.observe(s, cloudRunning = false, events = emptyList())
        assertTrue(Mission.TurnOn in s.done)
    }

    @Test fun replayCountsOnlyNewEvents() {
        val old = listOf(event(AuditAction.LOGIN_SUCCESS, at = 5), event(AuditAction.FILE_UPLOAD, at = 6))
        var s = MissionTour.start(now = 100)
        s = MissionTour.observe(s, false, old)
        assertTrue(s.done.isEmpty())
        s = MissionTour.observe(s, false, old + event(AuditAction.FILE_UPLOAD, at = 150))
        assertEquals(setOf(Mission.SendFile), s.done)
    }

    @Test fun hiddenStillTicksButNeverShowsTheDoneCardUntilResumed() {
        var s = MissionTour.hide(MissionTour.initial(null, emptySet(), 0, false))
        s = MissionTour.observe(s, true, listOf(event(AuditAction.LOGIN_SUCCESS), event(AuditAction.FILE_UPLOAD), event(AuditAction.SHARE_CREATED)))
        assertEquals(TourStatus.Hidden, s.status)
        assertEquals(4, s.doneCount)
        assertEquals(TourStatus.Finished, MissionTour.resume(s).status)
    }

    @Test fun offerAndClosedTrackNothing() {
        val offer = MissionTour.initial(null, emptySet(), 0, finishedOldTour = true)
        assertTrue(MissionTour.observe(offer, true, listOf(event(AuditAction.LOGIN_SUCCESS))).done.isEmpty())
        val closed = MissionTour.close(MissionTour.start(0))
        assertFalse(Mission.TurnOn in MissionTour.observe(closed, true, emptyList()).done)
    }

    @Test fun newlyDoneReportsTheLaptopMoment() {
        val before = MissionTour.observe(MissionTour.start(0), true, emptyList())
        val after = MissionTour.observe(before, true, listOf(event(AuditAction.LOGIN_SUCCESS)))
        assertEquals(setOf(Mission.OpenOnLaptop), MissionTour.newlyDone(before, after))
    }

    @Test fun missionWordsArePlain() {
        val banned = Regex("\\b(node|host|server|relay|tunnel|endpoint|peer|console)\\b", RegexOption.IGNORE_CASE)
        assertTrue(Mission.entries.none { banned.containsMatchIn(it.title) })
    }
}
