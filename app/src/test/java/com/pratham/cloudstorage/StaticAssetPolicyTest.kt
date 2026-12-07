package com.pratham.cloudstorage

import org.junit.Assert.*
import org.junit.Test

class StaticAssetPolicyTest {
    @Test fun `console entry points map to the web index`() {
        assertEquals("web/index.html", StaticAssetPolicy.assetPath(""))
        assertEquals("web/index.html", StaticAssetPolicy.assetPath("node/ABC123"))
        assertEquals("web/index.html", StaticAssetPolicy.assetPath("node/ABC123/"))
    }

    @Test fun `assets resolve inside the web folder only`() {
        assertEquals("web/assets/index-abc.js", StaticAssetPolicy.assetPath("assets/index-abc.js"))
        assertEquals("web/assets/main.css", StaticAssetPolicy.assetPath("node/ABC123/assets/main.css"))
    }

    @Test fun `traversal to other asset folders is refused`() {
        // The stale public/ and webui/ bundles (removed 2026-12-07) defaulted the login username to "admin".
        for (path in listOf(
            "../public/index.html", "assets/../../webui/index.html", "node/ABC123/../public/x.js",
            "./index.html", "%2e%2e/public/index.html", "..%2fpublic/index.html", "assets\\..\\x.js", "/etc/passwd",
            "assets/x.js\u0000",
        )) assertNull(path, StaticAssetPolicy.assetPath(path))
    }
}
