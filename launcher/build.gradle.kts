plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// BUILD TASK 1 (THE SPIKE): a disposable measurement app. It is a normal launchable app, NOT a HOME activity, so
// Projectivy keeps Home while it runs. Three arms with the same content, one package each so they can coexist:
//   a = Compose for TV, no app baseline profile      (dev.xgimitv.home.spike.a)
//   b = Compose for TV, with the app baseline profile (dev.xgimitv.home.spike.b)
//   c = plain Views + RecyclerView                    (dev.xgimitv.home.spike.c)
// The real Home UI replaces this after the decision recorded in docs/benchmarks/.
android {
    namespace = "dev.xgimitv.home.spike"
    // Compose 1.13.1 (BOM 2026.12.00) needs compileSdk 37.1 or later; the plan said 37 (divergence logged).
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "dev.xgimitv.home.spike"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.0.1-spike"
    }

    flavorDimensions += "arm"
    productFlavors {
        create("a") { dimension = "arm"; applicationIdSuffix = ".a" }
        create("b") { dimension = "arm"; applicationIdSuffix = ".b" }
        create("c") { dimension = "arm"; applicationIdSuffix = ".c" }
    }

    buildTypes {
        release {
            // Release-like: minified, not debuggable, profileable (see the manifest). Debug keystore: spike only.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Arms a and b share the Compose sources.
    sourceSets {
        getByName("a").kotlin.directories.add("src/compose/kotlin")
        getByName("b").kotlin.directories.add("src/compose/kotlin")
    }
}

// The spike has no unit tests; keep `./gradlew test` for :core and :tools from compiling every variant.
androidComponents {
    beforeVariants { builder -> builder.hostTests.values.forEach { it.enable = false } }
}

baselineProfile {
    // Generated on demand (:launcher:generateBReleaseBaselineProfile), never as a side effect of assemble.
    automaticGenerationDuringBuild = false
    saveInSrc = true
}

dependencies {
    implementation(libs.androidx.profileinstaller)

    "aImplementation"(platform(libs.androidx.compose.bom))
    "bImplementation"(platform(libs.androidx.compose.bom))
    listOf("aImplementation", "bImplementation").forEach { config ->
        add(config, libs.androidx.compose.foundation)
        add(config, libs.androidx.compose.ui)
        add(config, libs.androidx.tv.material)
        add(config, libs.androidx.activity.compose)
    }
    "cImplementation"(libs.androidx.recyclerview)
    // The Compose compiler plugin applies to every variant and insists on a runtime on the compile classpath;
    // compileOnly keeps it out of the arm c APK.
    "cCompileOnly"(platform(libs.androidx.compose.bom))
    "cCompileOnly"(libs.androidx.compose.runtime)
}

// The baselineprofile plugin creates one configuration per variant. Only arm b consumes the generated profile.
afterEvaluate {
    dependencies.add("bReleaseBaselineProfile", project(":baselineprofile"))
}
