package com.pratham.cloudstorage

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.pratham.cloudstorage.ui_v2.components.ScreenMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screens fade through to each other, briefly, and not at all with the system's remove-animations setting. */
class ScreenMotionTest {
    @Test fun removeAnimationsMakesScreenChangesInstant() {
        val still = ScreenMotion.transform(reduceMotion = true)
        assertEquals(EnterTransition.None, still.targetContentEnter)
        assertEquals(ExitTransition.None, still.initialContentExit)
        assertNull(still.sizeTransform)
    }

    @Test fun screenChangesAreAShortFadeThrough() {
        val moving = ScreenMotion.transform(reduceMotion = false)
        assertNotEquals(EnterTransition.None, moving.targetContentEnter)
        assertNotEquals(ExitTransition.None, moving.initialContentExit)
        assertNull("screens keep their size; only fade and rise", moving.sizeTransform)
        assertTrue("the old screen is gone before the new one arrives", ScreenMotion.EXIT_MS <= ScreenMotion.ENTER_DELAY_MS + 50)
        assertTrue("the whole change stays under a third of a second", ScreenMotion.ENTER_DELAY_MS + ScreenMotion.ENTER_MS + 40 <= 340)
    }
}
