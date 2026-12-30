import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.android.compose.screenshot")
    // Reads app/google-services.json (Firebase project for push notifications; see docs/production/FCM_SETUP.md).
    id("com.google.gms.google-services")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun readConfig(name: String): String {
    return (localProperties.getProperty(name) ?: System.getenv(name) ?: "").trim()
}

android {
    namespace = "com.pratham.cloudstorage"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pratham.cloudstorage"
        minSdk = 26
        targetSdk = 36
        versionCode = 24
        versionName = "1.0.6"
        manifestPlaceholders["appLinkHost"] = readConfig("APP_LINK_HOST").ifBlank { "invite.easystoragecloud.app" }
        buildConfigField("String", "APP_LINK_HOST", "\"${readConfig("APP_LINK_HOST")}\"")
        buildConfigField("String", "RELAY_BASE_URL", "\"${readConfig("RELAY_BASE_URL").ifBlank { "https://easy-storage-relay.onrender.com" }}\"")
        // Control backend (Cloudflare Workers, backend/). Override with CONTROL_API_BASE_URL in local.properties.
        buildConfigField("String", "CONTROL_API_BASE_URL", "\"${readConfig("CONTROL_API_BASE_URL").ifBlank { "https://easy-storage-control-api.pratham07work.workers.dev" }}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = readConfig("RELEASE_KEYSTORE_PATH").ifBlank { readConfig("RELEASE_STORE_FILE") }
            val keystorePassword = readConfig("RELEASE_KEYSTORE_PASSWORD").ifBlank { readConfig("RELEASE_STORE_PASSWORD") }
            val keyAlias = readConfig("RELEASE_KEY_ALIAS")
            val keyPassword = readConfig("RELEASE_KEY_PASSWORD")

            if (keystorePath.isNotBlank() && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword.ifBlank { keystorePassword }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val releaseConfig = signingConfigs.getByName("release")
            if (releaseConfig.storeFile != null && releaseConfig.storeFile!!.exists()) {
                signingConfig = releaseConfig
            } else if (readConfig("REQUIRE_RELEASE_SIGNING").toBoolean()) {
                throw GradleException("Release build requires valid signing configuration (RELEASE_KEYSTORE_PATH/RELEASE_STORE_FILE), but none was found.")
            }
        }
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.10"
    }
    experimentalProperties["android.experimental.enableScreenshotTest"] = true
    // Graphite review screenshots (Robolectric + Roborazzi). Off unless -PgraphiteShots is passed,
    // so the normal unit-test gate is unchanged. Output: app/build/outputs/roborazzi/.
    testOptions {
        unitTests.isIncludeAndroidResources = project.hasProperty("graphiteShots")
        unitTests.all {
            // On Linux, Robolectric encrypts with Conscrypt 2.5.2, which looks inside InetAddress. Java 17 refuses that unless
            // it is allowed here, and every encrypted connection in a test then fails. Phones don't need this.
            it.jvmArgs("--add-opens=java.base/java.net=ALL-UNNAMED")
            if (project.hasProperty("graphiteShots")) {
                it.systemProperty("roborazzi.test.record", "true")
                it.maxParallelForks = 4
                it.filter.includeTestsMatching("com.pratham.cloudstorage.ui_v2.shots.*")
            } else {
                it.exclude("**/ui_v2/shots/**")
            }
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
        }
    }
}


dependencies {
    implementation(project(":node-core"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.6.2")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation(platform("androidx.compose:compose-bom:2023.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // WorkManager for background sync jobs
    implementation("androidx.work:work-runtime-ktx:2.8.1")
    // Push notifications only: no Analytics, no Crashlytics.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    // Google Play's own update screen (AppUpdater).
    implementation("com.google.android.play:app-update:2.1.0")

    // Ktor for embedded web server
    implementation("io.ktor:ktor-server-core:2.2.4")
    implementation("io.ktor:ktor-server-netty:2.2.4")
    implementation("io.ktor:ktor-server-cors:2.2.4")
    implementation("io.ktor:ktor-server-double-receive:2.2.4")
    implementation("io.ktor:ktor-server-status-pages:2.2.4")
    implementation("io.ktor:ktor-server-content-negotiation:2.2.4")
    implementation("io.ktor:ktor-serialization-gson:2.2.4")
    implementation("io.ktor:ktor-client-core:2.2.4")
    implementation("io.ktor:ktor-client-okhttp:2.2.4")
    // implementation("io.ktor:ktor-client-websocket:2.2.4")
    implementation("com.google.code.gson:gson:2.10.1")

    // WebRTC for peer-to-peer data channel file transfer
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("org.apache.commons:commons-compress:1.26.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation(testFixtures(project(":node-core")))
    testImplementation("io.ktor:ktor-server-test-host:2.2.4")
    testImplementation(platform("androidx.compose:compose-bom:2023.10.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.20.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.20.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2023.10.00"))
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    screenshotTestImplementation("com.android.tools.screenshot:screenshot-validation-api:0.0.1-alpha10")
    screenshotTestImplementation("androidx.compose.ui:ui-tooling")
    screenshotTestImplementation("com.google.guava:guava:33.3.1-jre")
}
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:1.9.10")
        force("org.jetbrains.kotlin:kotlin-stdlib-common:1.9.10")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.10")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.10")
    }
}
