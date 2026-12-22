package com.pratham.cloudstorage.ui_v2.shots

import android.provider.Settings
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment

/**
 * Turns on "Remove animations" for a review shot. An endless animation (the weather, a progress sweep) otherwise
 * keeps Robolectric busy for minutes per image, because it waits for the screen to go quiet.
 */
class StillAnimations : ExternalResource() {
    override fun before() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
}
