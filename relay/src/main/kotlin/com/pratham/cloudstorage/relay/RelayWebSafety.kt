package com.pratham.cloudstorage.relay

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import java.security.MessageDigest
import java.util.Base64

/**
 * What a browser may do with an answer from this address. Every phone's files and everyone's console share one origin,
 * so a page on somebody's drive must never run here as if it were the console.
 */
internal object RelayWebSafety {
    /** For anything a phone sends: it can be downloaded, shown as a picture or played, but never run as a page. */
    const val PHONE_ANSWER_POLICY = "sandbox; default-src 'none'; frame-ancestors 'none'"
    private const val HSTS = "Strict-Transport-Security"
    private const val CSP = "Content-Security-Policy"
    private const val YEAR = 31_536_000

    /** Set by the relay alone. A phone (or something posing as one) must not decide them for this address. */
    private val OWN_HEADERS = setOf(
        CSP, "Content-Security-Policy-Report-Only", HSTS, "X-Content-Type-Options", "X-Frame-Options", "X-Robots-Tag",
        "Referrer-Policy", "Permissions-Policy", "Set-Cookie", "Clear-Site-Data", "Service-Worker-Allowed", "Refresh", "Location"
    ).map { it.lowercase() }.toSet()

    fun isOwnHeader(name: String): Boolean = name.lowercase() in OWN_HEADERS

    /** Headers that say who is calling. A caller can write anything in them, so none is passed on. */
    private val ADDRESS_HEADERS = setOf(
        "x-forwarded-for", "forwarded", "x-real-ip", "cf-connecting-ip", "cf-connecting-ipv6", "true-client-ip", "x-client-ip"
    )

    fun isAddressHeader(name: String): Boolean = name.lowercase() in ADDRESS_HEADERS

    private val ADDRESS = Regex("[0-9A-Fa-f:.]{3,45}")

    /**
     * The address the phone counts sign-in attempts by. Render sits behind Cloudflare, which writes CF-Connecting-IP
     * itself, over anything the caller sent. Anywhere else a caller could write that header, so the connection counts.
     */
    fun callerAddress(connection: String, cloudflareHeader: String?, onRender: Boolean): String =
        cloudflareHeader?.trim()?.takeIf { onRender && it.matches(ADDRESS) } ?: connection

    fun apply(call: ApplicationCall) {
        val path = call.request.path()
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("Referrer-Policy", "no-referrer")
        call.response.header(HSTS, "max-age=$YEAR")
        // Share links and consoles are private: they don't belong in search results.
        call.response.header("X-Robots-Tag", "noindex, nofollow")
        if (path.startsWith("/api/")) call.response.header(CSP, PHONE_ANSWER_POLICY)
        else call.response.header("X-Frame-Options", "DENY")
    }

    private fun resource(name: String): ByteArray? = javaClass.classLoader.getResource("static/$name")?.readBytes()

    private val console: ByteArray? by lazy { resource("index.html") }
    private val icon: ByteArray? by lazy { resource("favicon.svg") }

    /** Only the console's own scripts may run. The small one inside the page is allowed by its exact text. */
    fun consolePolicy(html: String): String {
        val inline = Regex("<script>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).findAll(html).joinToString("") {
            val hash = MessageDigest.getInstance("SHA-256").digest(it.groupValues[1].toByteArray())
            " 'sha256-${Base64.getEncoder().encodeToString(hash)}'"
        }
        return "script-src 'self'$inline; object-src 'self' blob:; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"
    }

    private val policy by lazy { console?.let { consolePolicy(String(it)) } }

    suspend fun respondConsole(call: ApplicationCall) {
        val page = console ?: return respondNotFound(call)
        // The page names the current script, so a browser must ask for it every time.
        call.response.header(HttpHeaders.CacheControl, "no-cache")
        call.response.header(CSP, policy!!)
        call.respondBytes(page, ContentType.Text.Html)
    }

    suspend fun respondIcon(call: ApplicationCall) {
        val bytes = icon ?: return respondNotFound(call)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
        call.respondBytes(bytes, ContentType.Image.SVG)
    }

    suspend fun respondNotFound(call: ApplicationCall) {
        call.response.header(CSP, "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'")
        call.respondText(NOT_FOUND_PAGE, ContentType.Text.Html, HttpStatusCode.NotFound)
    }

    private val NOT_FOUND_PAGE = """<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Page not found · Enablit</title>
  <style>
    :root { color-scheme: light dark; --bg: #F0F0ED; --surface: #FFFFFF; --text: #1B1D1F; --muted: #55595E; --line: #1B1D1F; }
    @media (prefers-color-scheme: dark) { :root { --bg: #151719; --surface: #1F2225; --text: #F0F0ED; --muted: #A9AEB4; --line: #565B61; } }
    body { margin: 0; min-height: 100vh; display: grid; place-items: center; padding: 24px; box-sizing: border-box; background: var(--bg); color: var(--text); font: 16px/1.5 system-ui, sans-serif; }
    main { max-width: 26rem; background: var(--surface); border: 2px solid var(--line); border-radius: 8px; padding: 24px; }
    h1 { margin: 0 0 8px; font-size: 1.5rem; } p { margin: 0 0 16px; color: var(--muted); } a { color: var(--text); font-weight: 600; }
  </style>
</head>
<body>
  <main>
    <h1>There's nothing at this address</h1>
    <p>If someone sent you a link, copy all of it and try again. The part after the # belongs to it too.</p>
    <a href="/">Go to Enablit</a>
  </main>
</body>
</html>
"""
}
