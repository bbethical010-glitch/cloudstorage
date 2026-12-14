package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.ui_v2.screens.SETUP_MIN_PASSWORD
import com.pratham.cloudstorage.ui_v2.screens.setupNameError
import com.pratham.cloudstorage.ui_v2.screens.setupNameValid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setup keeps the old sheet's rules: name 1–64 characters, no control characters, password at least 8. */
class SetupRulesTest {
    @Test fun nameRulesMatchTheOldSheet() {
        assertFalse(setupNameValid(""))
        assertFalse(setupNameValid("   "))
        assertNull(setupNameError(""))            // empty: Next stays off, no scolding
        assertTrue(setupNameValid("alice"))
        assertTrue(setupNameValid(" alice "))     // trimmed, as before
        assertTrue(setupNameValid("a".repeat(64)))
        assertFalse(setupNameValid("a".repeat(65)))
        assertNotNull(setupNameError("a".repeat(65)))
        assertFalse(setupNameValid("ali\u0007ce"))
        assertNotNull(setupNameError("ali\u0007ce"))
    }

    @Test fun passwordMinimumIsUnchanged() = assertEquals(8, SETUP_MIN_PASSWORD)
}
