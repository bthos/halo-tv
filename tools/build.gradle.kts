plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

// Host-side CLI. Today: `card validate <cards.json>`. The doctor | handover | restore | bench commands wire the
// planner, Installer and bench parsers to a real adb transport and arrive with the launcher build.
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
