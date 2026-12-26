package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityOrderTest {
    private fun names(capacity: Int, vararg events: Pair<String, Long>) = ActivityRingBuffer(capacity)
        .apply { events.forEach { (name, at) -> add(ActivityEvent("delete", name, "owner", at)) } }.getAll().map { it.fileName }

    @Test fun `of two in the same millisecond the later one comes first`() {
        assertEquals(listOf("third", "second", "first"), names(50, "first" to 5L, "second" to 5L, "third" to 5L))
        assertEquals("also once the oldest are dropped", listOf("third", "second"), names(2, "first" to 5L, "second" to 5L, "third" to 5L))
    }

    @Test fun `the newest time comes first`() = assertEquals(listOf("late", "early"), names(50, "late" to 9L, "early" to 5L))
}
