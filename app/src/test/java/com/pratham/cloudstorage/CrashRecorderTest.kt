package com.pratham.cloudstorage

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashRecorderTest {
    @Test fun crashRecordKeepsClassesAndFramesButNoMessages() {
        val secret = "Bearer abc.def token=hunter2 /storage/emulated/0/private.txt"
        val error = IllegalStateException(secret, java.io.IOException("also $secret"))
        val record = CrashRecorder.record("DefaultDispatcher-worker-1", error, Instant.parse("2026-12-10T09:00:00Z"))
        assertTrue(record, record.startsWith("Uncaught crash (UTC): 2026-12-10T09:00:00Z thread=DefaultDispatcher-worker-1"))
        assertTrue(record, record.contains("java.lang.IllegalStateException"))
        assertTrue(record, record.contains("java.io.IOException"))
        assertTrue(record, record.contains("CrashRecorderTest"))
        assertFalse(record, record.contains("hunter2") || record.contains("abc.def") || record.contains("private.txt"))
    }

    @Test fun exitReasonsAreNamed() {
        assertEquals("CRASH_NATIVE", CrashRecorder.reasonName(5))
        assertEquals("ANR", CrashRecorder.reasonName(6))
        assertEquals("FREEZER", CrashRecorder.reasonName(14))
        assertEquals("UNKNOWN(99)", CrashRecorder.reasonName(99))
        assertEquals("1970-01-01T00:00:01Z reason=LOW_MEMORY status=0 importance=125", CrashRecorder.exitLine(1_000, 3, 0, 125))
    }

    @Test fun reportShowsTheCrashSectionOnlyWhenThereIsSomethingToShow() {
        val relay = RelayDiagnosticsState()
        val without = DiagnosticReport.create(emptyList(), relay, emptyList())
        assertFalse(without.contains("Crashes and recent app exits"))
        val with = DiagnosticReport.create(emptyList(), relay, emptyList(), crashes = listOf("2026-12-10T09:00:00Z reason=CRASH_NATIVE status=4 importance=100"))
        assertTrue(with, with.contains("Crashes and recent app exits\n2026-12-10T09:00:00Z reason=CRASH_NATIVE"))
    }
}
