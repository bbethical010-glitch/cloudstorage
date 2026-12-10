package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLaunchGuidanceTest {
    @Test fun restrictiveOemFamiliesAreRecognisedByManufacturerOrBrand() {
        assertEquals(AutoLaunchGuidance.Family.OPLUS, AutoLaunchGuidance.family("OnePlus", "OnePlus"))
        assertEquals(AutoLaunchGuidance.Family.OPLUS, AutoLaunchGuidance.family("OPPO", "realme"))
        assertEquals(AutoLaunchGuidance.Family.OPLUS, AutoLaunchGuidance.family("realme", null))
        assertEquals(AutoLaunchGuidance.Family.VIVO, AutoLaunchGuidance.family("vivo", "iQOO"))
        assertEquals(AutoLaunchGuidance.Family.XIAOMI, AutoLaunchGuidance.family("Xiaomi", "POCO"))
        assertEquals(AutoLaunchGuidance.Family.HUAWEI, AutoLaunchGuidance.family("HONOR", "HONOR"))
    }

    @Test fun phonesWithoutAnAutoLaunchGateGetNoCard() {
        assertNull(AutoLaunchGuidance.family("Google", "google"))
        assertNull(AutoLaunchGuidance.family("samsung", "samsung"))
        assertNull(AutoLaunchGuidance.family(null, null))
    }

    @Test fun everyFamilyNamesTheSettingAndTheApp() {
        AutoLaunchGuidance.Family.values().forEach { family ->
            val steps = AutoLaunchGuidance.steps(family)
            assertTrue(steps, steps.contains("Easy Storage Cloud"))
            assertTrue(steps, steps.startsWith("Open Settings, search for"))
        }
        assertTrue(AutoLaunchGuidance.steps(AutoLaunchGuidance.Family.OPLUS).contains("“Auto launch”"))
    }
}
