import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin module: turns one bank SMS into a card event. No Android dependencies, like the engine,
// so every template is tested on the laptop's JVM. Reading SMS on the phone comes later, in the app (M5).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Same bytecode level as :app, so the app can depend on this module.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}

dependencies {
    // Events carry engine types (Paise, LedgerEntry), so whoever uses this module sees the engine too
    api(project(":core:engine"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotest.assertions.core)
}

tasks.test {
    useJUnitPlatform()
}
