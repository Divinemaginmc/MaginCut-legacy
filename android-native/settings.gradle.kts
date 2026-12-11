// MaginCut's native Kotlin + Jetpack Compose app, based on the Concat Rust
// engine (src/crates/concat-mobile). It keeps Concat's application id so the
// Android app can preserve existing projects and settings.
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
rootProject.name = "MaginCut"
include(":app")
