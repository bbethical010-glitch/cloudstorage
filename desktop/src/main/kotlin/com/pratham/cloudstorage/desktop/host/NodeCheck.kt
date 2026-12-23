package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.SecretSlot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.UUID

/**
 * Turns a throwaway cloud on and off on the runtime this app brought along: the installed app has fewer Java modules
 * than the tests run with. Its key is only in memory, its drive doesn't exist, and nothing reaches the relay.
 */
object NodeCheck {
    fun run(): String {
        val folder = Files.createTempDirectory("enablit-check")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            return ComputerData.open(folder.resolve("data")) { InMemory() }.use { data ->
                // Port 9 of this computer: nothing answers there.
                val node = ComputerNode(data, scope, relayBaseUrl = "https://127.0.0.1:9")
                try {
                    val password = UUID.randomUUID().toString()
                    NodeSecurity.establishLocalOwner(data.accounts, "check", password)
                    runBlocking { node.choose(DriveChoice("none", "", "None")); node.start() }
                    node.state.value.failure?.let { throw it }
                    val here = "http://127.0.0.1:${node.state.value.localPort}"
                    val page = ask("$here/")
                    val signIn = ask("$here/api/auth/login", """{"username":"check","password":"$password"}""")
                    check(page == 200 && signIn == 200) { "page=$page signIn=$signIn" }
                    "page=$page signIn=$signIn"
                } finally { node.stopAndWait() }
            }
        } finally { scope.cancel(); folder.toFile().deleteRecursively() }
    }

    private fun ask(url: String, body: String? = null): Int = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 5_000; readTimeout = 20_000
        if (body != null) {
            requestMethod = "POST"; doOutput = true; setRequestProperty("Content-Type", "application/json")
            outputStream.use { it.write(body.toByteArray()) }
        }
        responseCode
    }

    private class InMemory : SecretSlot {
        private var key: ByteArray? = null
        override fun read() = key?.copyOf()
        override fun create(secret: ByteArray) { key = secret.copyOf() }
        override fun delete() { key = null }
    }
}
