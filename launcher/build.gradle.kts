plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "dev.xgimitv.home"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "dev.xgimitv.home"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Sideloaded onto the owner's projector over adb; there is no store key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // The device profiles, the presets and the design-system fonts ship as they are, from where they are maintained.
    sourceSets.getByName("main").assets.directories.addAll(listOf("../profiles", "../presets", "../design-system/fonts"))
    androidResources.ignoreAssetsPatterns.add("*.css")
}

// The app has no unit tests of its own (its rules live in :core); keep `./gradlew test` from compiling every variant.
androidComponents {
    beforeVariants { builder -> builder.hostTests.values.forEach { it.enable = false } }
}

baselineProfile {
    // Generated on demand (:launcher:generateReleaseBaselineProfile), never as a side effect of assemble.
    automaticGenerationDuringBuild = false
    saveInSrc = true
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.profileinstaller)
    // QR code of the phone setup address.
    implementation(libs.zxing.core)
    baselineProfile(project(":baselineprofile"))
}
