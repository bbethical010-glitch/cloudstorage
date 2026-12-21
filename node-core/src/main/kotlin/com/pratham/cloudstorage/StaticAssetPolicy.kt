package com.pratham.cloudstorage

/**
 * Maps a request path to a bundled web-console asset. Only files under `assets/web/` may be
 * served: `..`, backslashes, encoded dots/slashes and control characters are refused, so other
 * asset folders (and anything outside the APK's assets) can never be reached.
 */
object StaticAssetPolicy {
    private val nodeBase = Regex("^node/[a-zA-Z0-9]+/?$")

    /** The asset path to open, or null when the request must be refused (404). */
    fun assetPath(requestPath: String): String? {
        if (requestPath.any { it == '\\' || it.isISOControl() }) return null
        if (requestPath.contains('%')) return null // no encoded traversal (%2e, %2f, …)
        val relative = when {
            requestPath.isEmpty() -> return "web/index.html"
            nodeBase.matches(requestPath) -> return "web/index.html"
            requestPath.startsWith("node/") -> requestPath.substringAfter("node/").substringAfter("/")
            else -> requestPath
        }
        if (relative.isEmpty()) return "web/index.html"
        val segments = relative.split('/')
        if (segments.any { it == ".." || it == "." } || relative.startsWith("/")) return null
        return "web/$relative"
    }
}
