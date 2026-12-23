package com.pratham.cloudstorage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignInLimiterTest {
    private var time = 0L
    private val limiter = SignInLimiter { time }

    @Test fun `one address gets ten tries a minute and does not use up anyone else's`() {
        assertEquals(10, (1..40).count { limiter.allows("203.0.113.9") })
        assertTrue(limiter.allows("198.51.100.4"), "The owner, elsewhere, can still sign in")
        time += 60_001
        assertTrue(limiter.allows("203.0.113.9"))
    }

    @Test fun `guessing from many addresses is slowed down as well`() {
        assertEquals(30, (1..500).count { limiter.allows("203.0.113.$it") })
        assertFalse(limiter.allows("198.51.100.4"))
        time += 60_001
        assertTrue(limiter.allows("198.51.100.4"))
    }
}
