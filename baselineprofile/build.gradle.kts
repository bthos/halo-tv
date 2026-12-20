plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

// Producer of the app baseline profile for arm b. Needs an API 33+ device (the XK03H is API 30 and locked), so
// profile generation runs on a Gradle Managed Device; see docs/benchmarks for what was actually used.
android {
    namespace = "dev.xgimitv.home.baselineprofile"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        minSdk = 28
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":launcher"

    // Only arm b gets a profile.
    experimentalProperties["android.experimental.self-instrumenting"] = true
    defaultConfig.missingDimensionStrategy("arm", "b")

    testOptions.managedDevices.localDevices {
        create("pixel6Api33") {
            device = "Pixel 6"
            apiLevel = 33
            systemImageSource = "aosp-atd"
            testedAbi = "x86_64"
        }
    }
}

baselineProfile {
    managedDevices += "pixel6Api33"
    useConnectedDevices = false
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
