package com.pratham.cloudstorage.desktop.secrets

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/** Checks this computer's key store with the app's own code and runtime, under names of its own: never the owner's key. */
object KeyCheck {
    data class Result(val ok: Boolean, val nodeId: String?, val millis: Long, val detail: String)

    /** Makes a key, closes, opens again and expects the same address, then deletes it. */
    fun run(): Result {
        val started = System.currentTimeMillis()
        val folder = Files.createTempDirectory("enablit-key-check")
        val name = "key-check-${UUID.randomUUID()}"
        fun <T> data(use: (ComputerData) -> T) = ComputerData.open(folder) { systemSecret(name, it) }.use(use)
        return try {
            val first = data { it.signer.identity().nodeId }
            val again = data { it.signer.identity().nodeId }
            check(first == again) { "the address changed after opening again" }
            data { it.forget {} }
            check(systemSecret(name, folder).read() == null) { "the key is still there after forgetting" }
            Result(true, first, System.currentTimeMillis() - started, "stored, read back after opening again, deleted")
        } catch (error: Exception) {
            Result(false, null, System.currentTimeMillis() - started, "${error.javaClass.simpleName}: ${error.message}")
        } finally {
            runCatching { systemSecret(name, folder).delete() }
            folder.toFile().deleteRecursively()
        }
    }

    /** For the check in CI that a second computer account can't read a key: leaves one in [folder] until [drop]. */
    fun keep(folder: File): String = held(folder.toPath()).use { it.signer.identity().nodeId }
    fun drop(folder: File) = held(folder.toPath()).use { it.forget {} }
    private fun held(folder: Path) = ComputerData.open(folder) { systemSecret("second-account-check", it) }
}
