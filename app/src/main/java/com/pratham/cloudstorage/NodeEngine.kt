package com.pratham.cloudstorage

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationCall

/** The web server the node runs on. */
internal fun nodeEngine(host: String, port: Int, module: Application.() -> Unit): ApplicationEngine =
    embeddedServer(Netty, host = host, port = port, configure = {
        // Request read timeout — time to read the full request body
        // Set to -1 to disable timeout for large archive uploads
        requestReadTimeoutSeconds = -1

        // Response write timeout
        responseWriteTimeoutSeconds = 600 // 10 minutes
    }) {
        intercept(ApplicationCallPipeline.Setup) {
            (call as? NettyApplicationCall)?.let { netty -> call.attributes.put(DropConnection) { netty.context.close() } }
        }
        module()
    }
