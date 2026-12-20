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
// DT0 (docs/production/DESKTOP_PLAN.md): Mac and Windows host app spike. Not part of check:gradle yet.
include(":desktop")
