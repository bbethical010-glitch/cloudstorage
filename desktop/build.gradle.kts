import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// The Mac and Windows host app (docs/production/DESKTOP_PLAN.md): puts the drive plugged into this computer online.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
}

dependencies {
    // The node itself, the same code the phone runs.
    implementation(project(":node-core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // The code behind "Show code"; the same version the phone's scanner library brings.
    implementation("com.google.zxing:core:3.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    // Win32 volume calls (drive letters, volume GUIDs, drive types), DPAPI and the macOS Keychain.
    implementation("net.java.dev.jna:jna-platform:5.14.0")

    testImplementation(kotlin("test-junit"))
    // What a screen reader is told about each screen (ScreensTest).
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class) testImplementation(compose.desktop.uiTestJUnit4)
    testImplementation(testFixtures(project(":node-core")))
    testImplementation("io.ktor:ktor-server-test-host:2.2.4")
}

kotlin {
    jvmToolchain(17)
}

// The drive tests run on real volumes in CI; its log is all there is to see why one failed.
// Classes side by side, each in a process of its own. Not in CI, where the drive tests share real volumes.
tasks.withType<Test>().configureEach { if (System.getenv("CI") == null) maxParallelForks = 3 }
tasks.withType<Test>().configureEach { testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }

// The look of the phone app: its colours, type, icons and the weather. One copy, in :app; these files use no Android.
// What needs the system (font files, "reduce motion") is written twice, under the same names.
val sharedLook = tasks.register<Sync>("sharedLook") {
    from("../app/src/main/java") {
        val look = "com/pratham/cloudstorage/ui_v2"
        include("$look/theme/GraphiteTokens.kt", "$look/theme/GraphiteTheme.kt", "$look/theme/TypeV2.kt", "$look/theme/FileTypeColors.kt",
            "$look/icons/LucideIcons.kt", "$look/components/weather/WeatherState.kt", "$look/components/weather/WeatherElement.kt")
    }
    into(layout.buildDirectory.dir("generated/sharedLook"))
}
kotlin.sourceSets["main"].kotlin.srcDir(sharedLook)

// The web console, from the one copy that `npm run build:embedded` makes for the phone.
tasks.named<ProcessResources>("processResources") {
    from("../app/src/main/assets") { include("web/**") }
    from("../app/src/main/res/font") { include("inter_*.ttf", "space_grotesk_*.ttf", "ibm_plex_mono_*.ttf"); into("font") }
}

// A relay on this computer only, for `:desktop:run`: running from source never uses the live one (see app/AppMode.kt).
tasks.register<JavaExec>("practiceRelay") {
    group = "application"
    description = "Starts the relay on this computer for trying the app from source."
    dependsOn(":relay:installDist")
    classpath = fileTree(project(":relay").layout.buildDirectory.dir("install/relay/lib"))
    mainClass.set("com.pratham.cloudstorage.relay.RelayServerKt")
    val data = layout.buildDirectory.dir("practice/relay").get().asFile
    doFirst { data.mkdirs() }
    environment("PORT", "8787"); environment("RELAY_DATA_DIR", data.path)
}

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
            // A jlinked runtime: EC keys need jdk.crypto.ec, the plist parser needs java.xml, the web server's library mentions
            // java.management. `Enablit --probe` starts the node on this runtime, so a missing one shows in CI.
            modules("java.xml", "jdk.crypto.ec", "java.naming", "jdk.unsupported", "java.instrument", "java.management", "jdk.security.auth")
            macOS {
                bundleID = "com.pratham.cloudstorage.desktop"
                // What macOS shows when it asks for the owner's permission; without a text it may refuse without asking.
                infoPlist {
                    val why = "Enablit puts the drive or folder you choose online for the people you allow."
                    extraKeysRawXml = listOf("RemovableVolumes", "NetworkVolumes", "DesktopFolder", "DocumentsFolder", "DownloadsFolder")
                        .joinToString("\n") { "<key>NS${it}UsageDescription</key><string>$why</string>" }
                }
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
