import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Logica pura, senza Android: regole antispam, numeri, vCard e unione. Si prova in pochi secondi sulla JVM.
plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }

dependencies {
    api(libs.libphonenumber)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.ez.vcard)
}

tasks.test {
    maxParallelForks = 4
    testLogging { events("failed", "skipped") }
}
