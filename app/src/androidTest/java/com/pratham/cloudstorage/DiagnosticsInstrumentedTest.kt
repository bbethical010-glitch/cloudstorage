package com.pratham.cloudstorage

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The log that goes along with a report, on a real phone. */
class DiagnosticsInstrumentedTest {
    @Test fun theLogOfAReportIsLiveAndRedacted() {
        DebugEventLogger.log("TEST_EVENT password=private-secret")
        val report = captureDiagnosticReport(ApplicationProvider.getApplicationContext<Application>())
        assertTrue(report.contains("TEST_EVENT"))
        assertFalse(report.contains("private-secret"))
        assertTrue(report.contains("App: ${BuildConfig.VERSION_NAME}"))
    }
}
