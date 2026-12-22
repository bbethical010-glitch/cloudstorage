package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Path-style document ids (the phone's storage, SD cards, USB drives): a child's id is the parent's plus its name. */
class SafChildrenTest {
    @Test fun childIdsFollowThePathStyle() {
        assertEquals("primary:DCIM/Camera/IMG_1.jpg", SafChildren.pathStyleChildId("primary:DCIM/Camera", "IMG_1.jpg"))
        assertEquals("primary:Photos", SafChildren.pathStyleChildId("primary:", "Photos"))
        assertEquals("1234-ABCD:Trip/day 1", SafChildren.pathStyleChildId("1234-ABCD:Trip", "day 1"))
    }

    @Test fun opaqueIdsAndUnsafeNamesAreNeverGuessed() {
        assertNull(SafChildren.pathStyleChildId("4711", "x"))
        listOf("", ".", "..", "a/b").forEach { assertNull(it, SafChildren.pathStyleChildId("primary:DCIM", it)) }
    }
}
