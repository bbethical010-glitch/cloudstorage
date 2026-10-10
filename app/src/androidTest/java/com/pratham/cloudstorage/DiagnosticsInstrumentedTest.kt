package com.pratham.cloudstorage

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.core.content.FileProvider
import com.pratham.cloudstorage.ui.theme.ESCTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class DiagnosticsInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun copyButtonUsesLiveRedactedReport() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = DiagnosticsViewModel(app, SavedStateHandle())
        compose.setContent { ESCTheme { DiagnosticsScreen(onBack = {}, model = model) } }
        compose.runOnIdle { DebugEventLogger.log("TEST_EVENT password=private-secret") }
        compose.onNodeWithText("Copy logs").performClick()
        compose.runOnIdle {
            val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val report = clipboard.primaryClip!!.getItemAt(0).text.toString()
            assertTrue(report.contains("TEST_EVENT"))
            assertFalse(report.contains("private-secret"))
            assertTrue(report.contains("App: ${BuildConfig.VERSION_NAME}"))
        }
    }

    @Test fun documentExportUsesFrozenSnapshotAndReportsCancellationAndFailure() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val state = SavedStateHandle()
        val model = DiagnosticsViewModel(app, state)
        val file = File.createTempFile("diagnostics-", ".txt", app.cacheDir)
        try {
            lateinit var snapshot: String
            val exportUri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            compose.runOnIdle {
                model.prepareDownload()
                snapshot = state.get<String>("pendingReport")!!
                DebugEventLogger.log("EVENT_AFTER_SNAPSHOT")
                model.save(exportUri)
            }
            compose.waitUntil(5_000) { !model.busy.value }
            assertEquals(snapshot, file.readText())
            assertTrue(model.message.value.startsWith("Logs saved"))
            compose.runOnIdle { model.prepareDownload(); model.save(null) }
            assertTrue(model.message.value.startsWith("Download cancelled"))
            compose.runOnIdle { model.prepareDownload(); model.save(android.net.Uri.parse("content://nonexistent.diagnostics.test/report")) }
            compose.waitUntil(5_000) { !model.busy.value }
            assertTrue(model.message.value.startsWith("Could not save logs"))
        } finally { file.delete() }
    }
}
