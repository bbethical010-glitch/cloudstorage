import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// DT0 spike (docs/production/DESKTOP_PLAN.md): proves the Mac and Windows host app can be built, packaged as
// .dmg and .msi, keep a node key in the OS's secure store, and see the external drives people plug in.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
}

dependencies {
    // The node itself, the same code the phone runs.
    implementation(project(":node-core"))
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    // Win32 volume calls (drive letters, volume GUIDs, drive types), DPAPI and the macOS Keychain.
    implementation("net.java.dev.jna:jna-platform:5.14.0")

    testImplementation(kotlin("test-junit"))
    testImplementation(testFixtures(project(":node-core")))
    testImplementation("io.ktor:ktor-server-test-host:2.2.4")
}

kotlin {
    jvmToolchain(17)
}

// The drive tests run on real volumes in CI; its log is all there is to see why one failed.
tasks.withType<Test>().configureEach { testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }

// The real relay for RealRelayTest, as a program of its own: it uses another Ktor version than the node.
tasks.named<Test>("test") {
    val relay = project(":relay").layout.buildDirectory.dir("install/relay/lib")
    dependsOn(":relay:installDist")
    inputs.dir(relay)
    systemProperty("enablit.relay.lib", relay.get().asFile.path)
}

compose.desktop {
    application {
        mainClass = "com.pratham.cloudstorage.desktop.MainKt"
        // jpackage misbehaves with Homebrew's JDK; CI uses Temurin. Locally, point this at a Temurin 17 to package.
        System.getenv("ENABLIT_PACKAGING_JDK")?.takeIf { it.isNotBlank() }?.let { javaHome = it }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Enablit"
            // jpackage needs MAJOR > 0 for a .dmg; the spike is not a release.
            packageVersion = "1.0.0"
            description = "Keeps your drive online with Enablit"
            vendor = "Enablit"
            // A jlinked runtime: EC keys need jdk.crypto.ec, the plist parser needs java.xml.
            modules("java.xml", "jdk.crypto.ec", "java.naming", "jdk.unsupported", "java.instrument", "jdk.security.auth")
            macOS {
                bundleID = "com.pratham.cloudstorage.desktop"
            }
            windows {
                menuGroup = "Enablit"
                // Fixed forever: Windows uses it to upgrade an installed Enablit in place.
                upgradeUuid = "d156d537-a0c8-41bd-ade0-4eb7feb1470d"
            }
        }
    }
}

// Headless check used by CI on each OS: lists drives and runs the key round trip, without a window.
tasks.register<JavaExec>("probe") {
    group = "verification"
    description = "Prints the drives and key-storage result for this machine (DT0 spike)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.pratham.cloudstorage.desktop.ProbeKt")
}
