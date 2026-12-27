package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Home cloud control answers a tap at once, and the service's own reports still decide. */
class NodeToggleFeedbackTest {
    @Test
    fun aTapShowsStartingOrStoppingAtOnce() {
        assertEquals(NodeStatus.STARTING, NodeToggleFeedback.pendingFor(isRunning = false))
        assertEquals(NodeStatus.STOPPING, NodeToggleFeedback.pendingFor(isRunning = true))
    }

    @Test
    fun pendingStatesBlockASecondTapAndAreNotRunning() {
        // The activity refuses taps while "starting" is set, which covers stopping too.
        for (pending in listOf(NodeStatus.STARTING, NodeStatus.STOPPING)) {
            assertEquals(NodeToggleFeedback.Flags(starting = true, running = false), NodeToggleFeedback.flagsFor(pending))
        }
        assertEquals(NodeToggleFeedback.Flags(starting = false, running = true), NodeToggleFeedback.flagsFor(NodeStatus.ACTIVE))
        assertEquals(NodeToggleFeedback.Flags(starting = false, running = false), NodeToggleFeedback.flagsFor(NodeStatus.STOPPED))
        assertEquals(NodeToggleFeedback.Flags(starting = false, running = false), NodeToggleFeedback.flagsFor(NodeStatus.ERROR))
    }

    @Test
    fun aTapTheServiceNeverActedOnFallsBackToTheRealState() {
        // Still showing the instant "starting", but the service stayed stopped: show stopped.
        assertEquals(NodeStatus.STOPPED, NodeToggleFeedback.resyncTo(NodeStatus.STARTING, NodeStatus.STARTING, NodeStatus.STOPPED))
        assertEquals(NodeStatus.ACTIVE, NodeToggleFeedback.resyncTo(NodeStatus.STOPPING, NodeStatus.STOPPING, NodeStatus.ACTIVE))
    }

    @Test
    fun aServiceReportIsNeverOverwritten() {
        // The service already reported something else: leave it.
        assertNull(NodeToggleFeedback.resyncTo(NodeStatus.ACTIVE, NodeStatus.STARTING, NodeStatus.ACTIVE))
        // The service is genuinely still starting: leave it.
        assertNull(NodeToggleFeedback.resyncTo(NodeStatus.STARTING, NodeStatus.STARTING, NodeStatus.STARTING))
    }

    @Test fun aCloudThatStartsItselfIsShownAsStartingAtOnce() {
        assertEquals(NodeStatus.STARTING, NodeToggleFeedback.whenItStartsItself(true, NodeStatus.STOPPED))
        assertEquals(NodeStatus.STARTING, NodeToggleFeedback.whenItStartsItself(true, NodeStatus.ERROR))
        assertEquals("the service knows better", null, NodeToggleFeedback.whenItStartsItself(true, NodeStatus.ACTIVE))
        assertEquals(null, NodeToggleFeedback.whenItStartsItself(false, NodeStatus.STOPPED))
    }
}
