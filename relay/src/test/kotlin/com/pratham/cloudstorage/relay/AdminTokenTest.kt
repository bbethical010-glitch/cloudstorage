package com.pratham.cloudstorage.relay

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** S18: the operator wake route only accepts the exact configured token; blank configuration disables it. */
class AdminTokenTest {
    @Test fun `exact token matches`() = assertTrue(adminTokenMatches("s3cret-operator-token", "s3cret-operator-token"))

    @Test fun `prefixes, different case, empty and blank configuration are refused`() {
        assertFalse(adminTokenMatches("s3cret-operator-token", "s3cret"))
        assertFalse(adminTokenMatches("s3cret-operator-token", "S3CRET-OPERATOR-TOKEN"))
        assertFalse(adminTokenMatches("s3cret-operator-token", ""))
        assertFalse(adminTokenMatches("", ""))
        assertFalse(adminTokenMatches("   ", "   "))
    }
}
