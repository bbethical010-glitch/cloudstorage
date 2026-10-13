plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

val ktorVersion = "2.3.7"

dependencies {
    implementation(kotlin("stdlib"))
    implementation("io.ktor:ktor-server-core-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-netty-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-websockets-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-cors-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-forwarded-header-jvm:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages-jvm:$ktorVersion")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("ch.qos.logback:logback-classic:1.4.14")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    testImplementation(kotlin("test-junit"))
    testImplementation("io.ktor:ktor-server-test-host-jvm:$ktorVersion")
    testImplementation("io.ktor:ktor-client-websockets-jvm:$ktorVersion")
}

tasks.test {
    environment("METERED_APP_NAME", "")
    environment("METERED_API_KEY", "")
    // The real registry writes relative to the process directory; isolate synthetic test data.
    val testWorkDir = layout.buildDirectory.dir("test-work")
    doFirst {
        delete(testWorkDir)
        testWorkDir.get().asFile.mkdirs()
    }
    workingDir(testWorkDir)
}

application {
    mainClass.set("com.pratham.cloudstorage.relay.RelayServerKt")
}

kotlin {
    jvmToolchain(17)
}
