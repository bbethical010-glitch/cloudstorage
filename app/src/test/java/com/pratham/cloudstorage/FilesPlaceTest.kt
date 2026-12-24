package com.pratham.cloudstorage

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FilesPlaceTest {
    /** Asked for while the list is drawn, where any exception ends the whole app, and the cloud with it. */
    @Test fun aFolderAddressThatCantBeUsedOnlyMeansNoPicture() {
        val place = PhoneFolder(Uri.parse("content://test/tree"))
        val photo = NativeDocument("1", "a.jpg", false, 10, 5, "image/jpeg")
        val context = RuntimeEnvironment.getApplication()
        assertNull(runBlocking { place.picture(context, photo, 64) })
        assertEquals(Uri.EMPTY, place.media(photo).first)
        // The viewer turns these into "Can't show this one here".
        assertThrows(IOException::class.java) { runBlocking { place.file(context, photo) } }
        assertThrows(IOException::class.java) { runBlocking { place.beginning(context, photo, 10) } }
    }
}
