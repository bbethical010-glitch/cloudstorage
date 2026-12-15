package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Test

/** G6: sizes use the decimal units Android and the web console show, never KiB/MiB/GiB. */
class TransferBytesTest {
    @Test fun decimalUnits() {
        assertEquals("unknown total", transferBytes(-1))
        assertEquals("999 bytes", transferBytes(999))
        assertEquals("2.0 KB", transferBytes(2_048))
        assertEquals("2.4 MB", transferBytes(2_400_000))
        assertEquals("140.0 MB", transferBytes(140_000_000))
        assertEquals("1.5 GB", transferBytes(1_500_000_000))
    }
}
