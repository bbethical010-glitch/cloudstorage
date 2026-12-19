package com.pratham.cloudstorage

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NodeSignerTest {
    private class MemoryVault : NodeKeyVault {
        private var key: NodeKey? = null
        override fun getOrCreate() = key ?: KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair().let { NodeKey(it.public.encoded, it.private) }.also { key = it }
        override fun delete() { key = null }
        fun publicKey() = getOrCreate().let { java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(it.publicKey)) }
    }

    private fun verifies(vault: MemoryVault, text: String, signature: String) = Signature.getInstance("SHA256withECDSA").run {
        initVerify(vault.publicKey()); update(text.toByteArray()); verify(Base64.getUrlDecoder().decode(signature))
    }

    @Test fun theAddressIsStableUntilRotated() {
        val signer = NodeSigner(MemoryVault())
        val id = signer.identity().nodeId
        assertTrue(isValidNodeId(id))
        assertEquals(id, signer.identity().nodeId)
        assertNotEquals(id, signer.rotate().nodeId)
    }

    @Test fun signsTheExactTextTheRelayChecks() {
        val vault = MemoryVault(); val signer = NodeSigner(vault); val id = signer.identity().nodeId
        val auth = signer.signChallenge(AgentChallengeMaterial("c1", "n1", id, "https://relay.example", 42))
        assertEquals(id, auth.nodeId)
        assertTrue(verifies(vault, "agent-auth-v1\nnodeId=$id\nchallengeId=c1\nnonce=n1\nrelayOrigin=https://relay.example\nexpiresAt=42", auth.signature))
        assertFailsWith<IllegalArgumentException> { signer.signChallenge(AgentChallengeMaterial("c1", "n1", "0".repeat(64), "https://relay.example", 42)) }
    }

    @Test fun signsTheExactTextTheBackendChecks() {
        val vault = MemoryVault(); val signer = NodeSigner(vault); val id = signer.identity().nodeId
        val signed = signer.signControlCheckin(7, "nonce", "ab".repeat(32))
        assertTrue(verifies(vault, "control-checkin-v1\nnodeId=$id\ntimestamp=7\nnonce=nonce\nbodySha256=${"ab".repeat(32)}", signed.signature))
    }
}
