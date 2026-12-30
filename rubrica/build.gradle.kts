import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.library)
}

android {
    namespace = "org.fossify.contacts"
    compileSdk = libs.versions.app.build.compileSDKVersion.get().toInt()
    defaultConfig { minSdk = libs.versions.app.build.minimumSDK.get().toInt() }
    buildFeatures { viewBinding = true }
    sourceSets { getByName("main").java.directories.add("src/main/kotlin") }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true // java.time e Base64 su Android 7
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
}

tasks.withType<KotlinCompile> { compilerOptions.jvmTarget.set(JvmTarget.JVM_17) }

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(project(":commons"))
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.autofit.text.view)
    implementation(libs.ez.vcard)
    implementation(libs.indicator.fast.scroll)
}
