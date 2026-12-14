package com.pratham.cloudstorage.ui_v2.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class FileTypeColorsTest {
    @Test
    fun classifiesByMimeThenExtension() {
        assertEquals(FileTypeClass.FOLDER, fileTypeClassOf(true, null, "Projects"))
        assertEquals(FileTypeClass.PDF, fileTypeClassOf(false, "application/pdf", "a"))
        assertEquals(FileTypeClass.PDF, fileTypeClassOf(false, null, "Q4-report.PDF"))
        assertEquals(FileTypeClass.IMAGE, fileTypeClassOf(false, "image/jpeg", "IMG_2048"))
        assertEquals(FileTypeClass.IMAGE, fileTypeClassOf(false, "application/octet-stream", "photo.heic"))
        assertEquals(FileTypeClass.VIDEO, fileTypeClassOf(false, "video/mp4", "clip"))
        assertEquals(FileTypeClass.AUDIO, fileTypeClassOf(false, null, "memo.m4a"))
        assertEquals(FileTypeClass.ARCHIVE, fileTypeClassOf(false, "application/zip", "backup"))
        assertEquals(FileTypeClass.ARCHIVE, fileTypeClassOf(false, null, "backup.tar.gz"))
        assertEquals(FileTypeClass.CODE, fileTypeClassOf(false, "text/plain", "RelayServer.kt"))
        assertEquals(FileTypeClass.DOCUMENT, fileTypeClassOf(false, "text/plain", "notes.txt"))
        assertEquals(FileTypeClass.DOCUMENT, fileTypeClassOf(false, null, "invoice.docx"))
        assertEquals(FileTypeClass.OTHER, fileTypeClassOf(false, null, "README"))
        assertEquals(FileTypeClass.OTHER, fileTypeClassOf(false, "", ""))
    }

    @Test
    fun everyClassHasATintInBothThemes() {
        for (colors in listOf(GraphiteLightColors, GraphiteDarkColors)) {
            FileTypeClass.entries.forEach { colors.fileTypeColor(it) }
        }
        assertEquals(GraphiteLightColors.ftFolder, GraphiteLightColors.fileTypeColor(FileTypeClass.FOLDER))
        assertEquals(GraphiteDarkColors.ftPdf, GraphiteDarkColors.fileTypeColor(FileTypeClass.PDF))
    }
}
