import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.security.MessageDigest

// The Mac and Windows host app (docs/production/DESKTOP_PLAN.md): puts the drive plugged into this computer online.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
}

val mediaPrograms = configurations.create("mediaPrograms")
val cpu = when (System.getProperty("os.arch")) { "aarch64", "arm64" -> "arm64"; else -> "x86_64" }

dependencies {
    // The node itself, the same code the phone runs.
    implementation(project(":node-core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // The code behind "Show code"; the same version the phone's scanner library brings.
    implementation("com.google.zxing:core:3.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    // Draws PDFs in the window, in plain Java. Nothing of it is on the way of anything else.
    implementation("org.apache.pdfbox:pdfbox:3.0.8")
    // Many scanners pack their pages this way; without it such a page stays white.
    runtimeOnly("org.apache.pdfbox:jbig2-imageio:3.0.4")
    // Win32 volume calls (drive letters, volume GUIDs, drive types), DPAPI and the macOS Keychain.
    implementation("net.java.dev.jna:jna-platform:5.14.0")

    // Finds other devices on the same Wi-Fi (host/ComputerRadio.kt). It only wants SLF4J besides, which is here already.
    implementation("org.jmdns:jmdns:3.6.5") { isTransitive = false }

    // Direct connections to browsers (WebRTC): the Java part, and the library for the computer this is built on, as with Compose.
    val webrtc = "dev.onvoid.webrtc:webrtc-java:1.0.2"
    implementation(webrtc) { isTransitive = false }
    val os = org.gradle.internal.os.OperatingSystem.current()
    val system = when { os.isMacOsX -> "macos"; os.isWindows -> "windows"; else -> "linux" }
    runtimeOnly("$webrtc:$system-${when (System.getProperty("os.arch")) { "aarch64", "arm64" -> "aarch64"; else -> "x86_64" }}") { isTransitive = false }

    // Reads iPhone photos, videos and songs (drives/Media.kt), as programs beside the app and not inside it. The newer one joins
    // the tiles of an iPhone photo, but on a Mac it needs macOS 15; there macOS itself reads those photos, and the older runs from 11 on.
    mediaPrograms("org.bytedeco:ffmpeg:" + when (system) { "macos" -> "6.1.1-1.5.10:macosx-$cpu"; "windows" -> "8.1.2-1.5.14:windows-$cpu"; else -> "8.1.2-1.5.14:linux-$cpu" } + "@jar")

    testImplementation(kotlin("test-junit"))
    // What a screen reader is told about each screen (ScreensTest).
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class) testImplementation(compose.desktop.uiTestJUnit4)
    testImplementation(testFixtures(project(":node-core")))
    testImplementation("io.ktor:ktor-server-test-host:2.2.4")
}

kotlin {
    jvmToolchain(17)
}

// The one place that says which version this is: desktop/gradle.properties. Three plain numbers, as Windows and macOS need them.
val desktopVersion = property("enablit.desktop.version").toString()
require(Regex("[1-9]\\d{0,2}\\.\\d{1,3}\\.\\d{1,5}").matches(desktopVersion)) { "enablit.desktop.version must be three numbers like 1.2.3, not $desktopVersion" }

// The drive tests run on real volumes in CI; its log is all there is to see why one failed.
// Classes side by side, each in a process of its own. Not in CI, where the drive tests share real volumes.
tasks.withType<Test>().configureEach { if (System.getenv("CI") == null) maxParallelForks = 3 }
tasks.withType<Test>().configureEach {
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        // One that hangs can only be found when its name was said before it began.
        if (System.getenv("CI") != null) events("started")
    }
}

// The look of the phone app: its colours, type, icons, the weather, the loading screen and the words of the history. One copy, in :app; these files use no Android.
// What needs the system (font files, "reduce motion") is written twice, under the same names.
val sharedLook = tasks.register<Sync>("sharedLook") {
    from("../app/src/main/java") {
        val look = "com/pratham/cloudstorage/ui_v2"
        include("$look/theme/GraphiteTokens.kt", "$look/theme/GraphiteTheme.kt", "$look/theme/TypeV2.kt", "$look/theme/FileTypeColors.kt",
            "$look/icons/LucideIcons.kt", "$look/components/weather/WeatherState.kt", "$look/components/weather/WeatherElement.kt",
            "$look/components/EnablitLoader.kt", "$look/components/DriveOnGround.kt", "$look/copy/HistoryCopy.kt")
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
    systemProperty("pdfbox.fontcache", temporaryDir.path) // Or the list of fonts ends up in the home folder.
    // What the installer holds, for the check that its licences are listed (LicencesTest).
    val bundled = configurations.named("runtimeClasspath")
    inputs.files(bundled)
    doFirst { systemProperty("enablit.bundled", bundled.get().files.joinToString(",") { it.name }) }
}

// FFmpeg without its parts for Java, where the installed app and `:desktop:run` find it (compose.application.resources.dir).
val mediaFolder = tasks.register<Sync>("mediaFolder") {
    val system = org.gradle.internal.os.OperatingSystem.current().let { if (it.isMacOsX) "macos" else if (it.isWindows) "windows" else "linux" }
    from({ mediaPrograms.map { zipTree(it) } }) {
        include("org/bytedeco/ffmpeg/*/*"); exclude("**/*jni*")
        eachFile { path = "$system/media/$name" }
        fileMode = 0b111_101_101
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("appResources"))
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(mediaFolder) }
tasks.named<Test>("test") {
    dependsOn(mediaFolder)
    val folder = layout.buildDirectory.dir("appResources/" + if (org.gradle.internal.os.OperatingSystem.current().isMacOsX) "macos" else if (org.gradle.internal.os.OperatingSystem.current().isWindows) "windows" else "linux")
    inputs.dir(folder); systemProperty("compose.application.resources.dir", folder.get().asFile.path)
}

compose.desktop {
    application {
        mainClass = "com.pratham.cloudstorage.desktop.MainKt"
        // jpackage misbehaves with Homebrew's JDK; CI uses Temurin. Locally, point this at a Temurin 17 to package.
        System.getenv("ENABLIT_PACKAGING_JDK")?.takeIf { it.isNotBlank() }?.let { javaHome = it }
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Enablit"
            packageVersion = desktopVersion
            description = "Keeps your drive online with Enablit"
            vendor = "Enablit"
            appResourcesRootDir.set(layout.buildDirectory.dir("appResources"))
            // A jlinked runtime: EC keys need jdk.crypto.ec, the plist parser needs java.xml, the web server's library mentions
            // java.management. `Enablit --probe` starts the node on this runtime, so a missing one shows in CI.
            modules("java.xml", "jdk.crypto.ec", "java.naming", "jdk.unsupported", "java.instrument", "java.management", "jdk.security.auth")
            macOS {
                iconFile.set(project.file("icons/enablit.icns"))
                bundleID = "com.pratham.cloudstorage.desktop"
                // What macOS shows when it asks for the owner's permission; without a text it may refuse without asking.
                infoPlist {
                    val why = "Enablit puts the drive or folder you choose online for the people you allow."
                    extraKeysRawXml = listOf("RemovableVolumes", "NetworkVolumes", "DesktopFolder", "DocumentsFolder")
                        .joinToString("\n") { "<key>NS${it}UsageDescription</key><string>$why</string>" } +
                        // Asked at the first file saved from another device.
                        "\n<key>NSDownloadsFolderUsageDescription</key><string>Enablit saves files from your other devices here, and puts this folder online only if you choose it.</string>" +
                        // Asked when a browser on the same network is about to connect directly.
                        "\n<key>NSLocalNetworkUsageDescription</key><string>Enablit finds your other devices on this network and sends files straight to them, which is faster.</string>" +
                        "\n<key>NSBonjourServices</key><array><string>_enablit._tcp</string></array>"
                }
            }
            windows {
                iconFile.set(project.file("icons/enablit.ico"))
                menuGroup = "Enablit"
                shortcut = true
                // Fixed forever: Windows uses it to upgrade an installed Enablit in place.
                upgradeUuid = "d156d537-a0c8-41bd-ade0-4eb7feb1470d"
            }
        }
    }
}

/**
 * What gets published: the installer under the name people download, a `.sha256` file beside it, and `release-<platform>.json`,
 * from which `backend/scripts/publish-desktop.mjs` and the website take the version, size and checksum.
 */
val mac = org.gradle.internal.os.OperatingSystem.current().isMacOsX
tasks.register("release") {
    group = "distribution"
    description = "Builds this computer's installer with its checksum into desktop/build/release."
    dependsOn(if (mac) "packageDmg" else "packageMsi")
    val from = layout.buildDirectory.file(if (mac) "compose/binaries/main/dmg/Enablit-$desktopVersion.dmg" else "compose/binaries/main/msi/Enablit-$desktopVersion.msi")
    val into = layout.buildDirectory.dir("release")
    val platform = if (mac) "macos" else "windows"
    // Built on the machine that will run it, so the name says what this one is.
    val arch = when (System.getProperty("os.arch")) { "aarch64", "arm64" -> "arm64"; else -> "x64" }
    val name = "Enablit-$desktopVersion-${if (mac) "mac" else "windows"}-$arch.${if (mac) "dmg" else "msi"}"
    inputs.file(from); inputs.property("name", name); outputs.dir(into)
    doLast {
        val folder = into.get().asFile; folder.deleteRecursively(); folder.mkdirs()
        val file = from.get().asFile.copyTo(File(folder, name))
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val part = ByteArray(1 shl 16); while (true) { val n = input.read(part); if (n < 0) break; digest.update(part, 0, n) } }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        File(folder, "$name.sha256").writeText("$sha256  $name\n")
        File(folder, "release-$platform.json").writeText("{\"platform\":\"$platform\",\"arch\":\"$arch\",\"version\":\"$desktopVersion\",\"file\":\"$name\",\"bytes\":${file.length()},\"sha256\":\"$sha256\"}\n")
        println("$name ${file.length()} bytes, sha256 $sha256")
    }
}

// Headless check used by CI on each OS: lists drives and runs the key round trip, without a window.
tasks.register<JavaExec>("probe") {
    group = "verification"
    description = "Prints the drives and key-storage result for this machine (DT0 spike)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.pratham.cloudstorage.desktop.ProbeKt")
}
