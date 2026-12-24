// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "1.9.22" apply false
    id("org.jetbrains.kotlin.jvm") version "1.9.22" apply false
    id("com.android.compose.screenshot") version "0.0.1-alpha10" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
    // Compose Multiplatform for the desktop app; 1.6.0 pairs with Kotlin 1.9.22.
    id("org.jetbrains.compose") version "1.6.0" apply false
}
