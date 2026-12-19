pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "xgimi-tv"

// JVM-only modules first: they need a JDK and nothing else (no Android SDK).
// Build task 1 (the spike) adds :launcher, :benchmark and :baselineprofile.
include(":core", ":tools")
