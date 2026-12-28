package com.pratham.cloudstorage.host

import com.pratham.cloudstorage.PushService

/** Firebase as the app uses it, without Firebase: what it was asked for, in order. */
internal class FakePush(var token: String? = "synthetic-token") : PushService {
    val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun on() { asked += "on" }
    override fun token(): String? { asked += "token"; return token }
    override fun off(): Boolean { asked += "off"; return true }
}
