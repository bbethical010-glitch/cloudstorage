package com.pratham.cloudstorage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MayChangeFilesTest {
    @Test fun finishedChangesCountAndUploadPartsAndAccountRequestsDoNot() {
        listOf("/api/uploads/v1/abc/complete", "/api/delete", "/api/folder", "/api/mkdir", "/api/rename", "/api/bulk_action", "/api/bin/x/restore",
            "/api/share/token/upload", "/api/offline/actions/1/file", "/api/something_new").forEach { assertTrue(it, mayChangeFiles(it)) }
        listOf("/api/uploads/v1/init", "/api/uploads/v1/abc/chunk", "/api/auth/login", "/api/favorites", "/api/profiles/1", "/api/shares",
            "/api/share/token/unlock", "/api/node/public").forEach { assertFalse(it, mayChangeFiles(it)) }
    }
}
