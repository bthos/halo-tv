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
include(":core", ":tools")

// The Android modules need an SDK (ANDROID_HOME / ANDROID_SDK_ROOT or sdk.dir in the git-ignored local.properties).
// Without one they are left out, so `./gradlew test` for :core and :tools keeps working on a bare JDK host.
val hasAndroidSdk = listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").any { !System.getenv(it).isNullOrBlank() } ||
    file("local.properties").takeIf { it.isFile }?.readLines().orEmpty().any { it.trimStart().startsWith("sdk.dir=") }
if (hasAndroidSdk) {
    include(":launcher", ":benchmark", ":baselineprofile")
}
