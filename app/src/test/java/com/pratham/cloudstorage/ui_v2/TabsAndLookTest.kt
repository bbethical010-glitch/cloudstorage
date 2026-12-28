package com.pratham.cloudstorage.ui_v2

import com.pratham.cloudstorage.ui_v2.components.otherLook
import com.pratham.cloudstorage.ui_v2.screens.AppTabV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class TabsAndLookTest {
    @Test fun theTabsFromLeftToRight() = assertEquals(listOf("Activity", "Files", "Home", "Sharing", "More"), AppTabV2.entries.filter { it.inNavBar }.map { it.label })

    @Test fun oneTapTurnsItLightOrDarkAndBackToThePhonesOwnLook() {
        assertEquals(ThemeMode.DARK, otherLook(dark = false, phoneIsDark = false)); assertEquals(ThemeMode.SYSTEM, otherLook(dark = true, phoneIsDark = false))
        assertEquals(ThemeMode.LIGHT, otherLook(dark = true, phoneIsDark = true)); assertEquals(ThemeMode.SYSTEM, otherLook(dark = false, phoneIsDark = true))
    }
}
