plugins {
    alias(libs.plugins.android.test)
}

// Macrobenchmark cold start of any spike arm: pass the package with `-e spike.pkg <package>` to `am instrument`.
android {
    namespace = "dev.xgimitv.home.benchmark"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        minSdk = 28
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":launcher"
    experimentalProperties["android.experimental.self-instrumenting"] = true
    flavorDimensions += "arm"
    productFlavors {
        create("a") { dimension = "arm" }
        create("b") { dimension = "arm" }
        create("c") { dimension = "arm" }
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
}

androidComponents {
    beforeVariants { it.enable = it.buildType == "benchmark" }
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
