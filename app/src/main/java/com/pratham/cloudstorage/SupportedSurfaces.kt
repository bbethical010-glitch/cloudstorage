package com.pratham.cloudstorage

/**
 * Release-surface contract for the repository. The canonical product is the
 * root Android host plus its browser console and the relay gateway. The
 * Capacitor and Tauri trees are retained for compatibility/history and are not
 * alternate root Gradle release artifacts.
 */
enum class ProductSurfaceKind {
    CANONICAL_ANDROID_HOST,
    CANONICAL_BROWSER_CONSOLE,
    CANONICAL_RELAY_GATEWAY,
    LEGACY_CAPACITOR_SHELL,
    LEGACY_TAURI_SHELL
}

data class ProductSurface(
    val kind: ProductSurfaceKind,
    val entryPoint: String,
    val artifactOwner: String,
    val supported: Boolean,
    val note: String
)

object SupportedSurfaces {
    const val CONTRACT_VERSION = "1"

    val canonical: List<ProductSurface> = listOf(
        ProductSurface(
            ProductSurfaceKind.CANONICAL_ANDROID_HOST,
            "app/:app",
            ":app",
            supported = true,
            note = "Native Kotlin/Compose node host, SAF and embedded local API"
        ),
        ProductSurface(
            ProductSurfaceKind.CANONICAL_BROWSER_CONSOLE,
            "ui/",
            "ui/ + app/embedded + relay/static",
            supported = true,
            note = "React/Vite console served by the embedded host or relay"
        ),
        ProductSurface(
            ProductSurfaceKind.CANONICAL_RELAY_GATEWAY,
            "relay/",
            ":relay",
            supported = true,
            note = "Ktor/Netty signaling and authenticated HTTP fallback gateway"
        )
    )

    val retainedWrappers: List<ProductSurface> = listOf(
        ProductSurface(
            ProductSurfaceKind.LEGACY_CAPACITOR_SHELL,
            "android/",
            "android/",
            supported = false,
            note = "Retained separately; not the canonical root Gradle :app target"
        ),
        ProductSurface(
            ProductSurfaceKind.LEGACY_TAURI_SHELL,
            "src-tauri/",
            "src-tauri/",
            supported = false,
            note = "Retained separately; not a canonical release artifact"
        )
    )

    val all: List<ProductSurface> = canonical + retainedWrappers

    fun requireCanonical(kind: ProductSurfaceKind): ProductSurface =
        canonical.firstOrNull { it.kind == kind }
            ?: throw IllegalArgumentException("Surface is not a canonical release entry point: $kind")
}
