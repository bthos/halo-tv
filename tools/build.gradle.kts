plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

// Host-side CLI: `card validate <cards.json>` and, for development, `screensaver enable|disable|status`. The doctor |
// handover | restore | bench commands wire the planner, Installer and bench parsers to the adb transport later.
// Talks to the projector only through AdbTransport, so every rule is testable with an in-memory fake.
dependencies {
    implementation(project(":core"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    applicationName = "xgimi-home"
    mainClass.set("dev.xgimitv.home.tools.CliKt")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("profilesDir", rootProject.layout.projectDirectory.dir("profiles").asFile.path)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
