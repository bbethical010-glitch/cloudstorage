package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultMetadataContractTest {
    private val valid = """
        {
          "format":"easy-storage-vault",
          "version":1,
          "kdf":{"version":1,"algorithm":"PBKDF2-HMAC-SHA-256","iterations":600000,"salt":"AAECAwQFBgcICQoLDA0ODw"},
          "verifier":"RVNDVgEDEBESExQVFhcYGRobaXMOvD2M3Bi52_6t4YUVj31Mt5LjFb_NqlVpx76IlD75ANzoXiNqPRJBxui3vg"
        }
    """.trimIndent()

    @Test fun `validates exact v1 metadata and canonicalizes it`() {
        val result = VaultMetadataContract.validate(valid)
        assertEquals(VaultMetadataContract.FORMAT, result.json["format"].asString)
        assertEquals(1, result.json["version"].asInt)
        assertEquals(valid.replace(Regex("\\s+"), ""), result.canonical)
    }

    @Test fun `rejects malformed versions kdf salt verifier and extra fields`() {
        val cases = listOf(
            valid.replace("\"version\":1", "\"version\":2"),
            valid.replace("\"iterations\":600000", "\"iterations\":599999"),
            valid.replace("AAECAwQFBgcICQoLDA0ODw", "AAECAw"),
            valid.replace("RVNDVgEDEBESExQVFhcYGRobaXMOvD2M3Bi52_6t4YUVj31Mt5LjFb_NqlVpx76IlD75ANzoXiNqPRJBxui3vg", "AAECAw"),
            valid.replaceFirst("}", ",\"unexpected\":true}"),
        )
        cases.forEach { assertThrows(IllegalArgumentException::class.java) { VaultMetadataContract.validate(it) } }
    }
}
