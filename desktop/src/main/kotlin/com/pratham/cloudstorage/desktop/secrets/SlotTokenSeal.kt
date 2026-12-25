package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.TokenSeal
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the sign-ins to other devices with AES-GCM under a key in [slot], one of its own. It is read when it is first needed,
 * so nobody without other devices is ever asked for it. Unlike the node's key it can be replaced: who loses it signs in again.
 */
internal class SlotTokenSeal(private val slot: () -> SecretSlot) : TokenSeal {
    private var loaded: SecretKeySpec? = null

    /** Throws [KeyUnavailable] when the system keeps the key back: then the sign-ins are still good, only not now. */
    @Synchronized private fun key(make: Boolean): SecretKeySpec? {
        loaded?.let { return it }
        val slot = slot()
        val kept = try { slot.read()?.takeIf { it.size == BYTES } } catch (error: KeyUnavailable) {
            if (error.reason == KeyUnavailable.Reason.REFUSED) throw error
            DebugEventLogger.failure("DEVICES_KEY", error); null
        }
        val bytes = kept ?: if (make) ByteArray(BYTES).also { SecureRandom().nextBytes(it); slot.delete(); slot.create(it) } else return null
        return SecretKeySpec(bytes, "AES").also { loaded = it }
    }

    override fun seal(token: String, about: String): String {
        val nonce = ByteArray(NONCE).also { SecureRandom().nextBytes(it) }
        val sealed = cipher(Cipher.ENCRYPT_MODE, key(make = true)!!, nonce, about).doFinal(token.toByteArray())
        return Base64.getEncoder().encodeToString(nonce + sealed)
    }

    override fun open(sealed: String, about: String): String? {
        val key = key(make = false) ?: return null
        return try {
            val bytes = Base64.getDecoder().decode(sealed)
            String(cipher(Cipher.DECRYPT_MODE, key, bytes.copyOf(NONCE), about).doFinal(bytes, NONCE, bytes.size - NONCE))
        } catch (error: GeneralSecurityException) { DebugEventLogger.failure("OTHER_DEVICE_SEAL", error); null }
        catch (error: IllegalArgumentException) { DebugEventLogger.failure("OTHER_DEVICE_SEAL", error); null }
    }

    private fun cipher(mode: Int, key: SecretKeySpec, nonce: ByteArray, about: String) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, nonce)); updateAAD(about.toByteArray()) }

    private companion object { const val BYTES = 32; const val NONCE = 12 }
}
