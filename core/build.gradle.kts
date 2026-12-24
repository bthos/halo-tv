plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// Pure Kotlin/JVM: no Android classes may be imported here. The app and the host CLI both depend on it,
// so everything testable without a device (profiles, config, launch actions, ranking, probe rules) lives here.
dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("profilesDir", rootProject.layout.projectDirectory.dir("profiles").asFile.path)
    systemProperty("presetsDir", rootProject.layout.projectDirectory.dir("presets").asFile.path)
    systemProperty("coreSrcDir", layout.projectDirectory.dir("src/main/kotlin").asFile.path)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
