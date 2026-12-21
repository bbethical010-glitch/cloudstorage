pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AndroidCloudStorage"
include(":app")
include(":relay")
// The node code shared by the phone app and the desktop app (docs/production/DESKTOP_PLAN.md, DT1).
include(":node-core")
// DT0 (docs/production/DESKTOP_PLAN.md): Mac and Windows host app spike. Not part of check:gradle yet.
include(":desktop")
