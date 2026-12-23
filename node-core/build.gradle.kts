import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The node itself, shared by the phone (:app) and the Mac/Windows app (:desktop): identity, accounts, sessions,
// shares, roles, routes and the relay tunnel. Pure JVM: no android.* (NodeCoreBoundaryTest). See DESKTOP_PLAN.md §3.
plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-test-fixtures` // The storage rules every host must keep, run by :app over SAF and by :desktop over a drive.
}

// Keep these equal to app/build.gradle.kts: this code runs inside the phone app, so a newer version here would
// change the phone's server.
val ktorVersion = "2.2.4"

dependencies {
    api("io.ktor:ktor-server-core:$ktorVersion")
    api("io.ktor:ktor-server-netty:$ktorVersion")
    for (plugin in listOf("cors", "double-receive", "status-pages", "content-negotiation")) api("io.ktor:ktor-server-$plugin:$ktorVersion")
    api("io.ktor:ktor-serialization-gson:$ktorVersion")
    api("io.ktor:ktor-client-core:$ktorVersion")
    api("io.ktor:ktor-client-okhttp:$ktorVersion")
    api("com.google.code.gson:gson:2.10.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    api("org.apache.commons:commons-compress:1.26.1")

    testFixturesImplementation(kotlin("test-junit"))

    testImplementation(kotlin("test-junit"))
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    compilerOptions {
        // Same bytecode level as :app, and only Java 8 APIs: the phone's minSdk 26 has nothing newer.
        jvmTarget.set(JvmTarget.JVM_1_8)
        freeCompilerArgs.add("-Xjdk-release=1.8")
    }
}
