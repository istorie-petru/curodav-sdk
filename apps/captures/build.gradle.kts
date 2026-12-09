import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "org.curodav.captures"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.curodav.captures"
        minSdk = 26
        targetSdk = 35
        versionCode = 10000
        versionName = "1.0.0"
    }
    buildFeatures { compose = true; buildConfig = true }
    // Release signing comes from keystore.properties (never committed): storeFile, storePassword, keyAlias, keyPassword.
    val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    if (keystore != null) signingConfigs.create("release") {
        storeFile = file(keystore.getProperty("storeFile")); storePassword = keystore.getProperty("storePassword")
        keyAlias = keystore.getProperty("keyAlias"); keyPassword = keystore.getProperty("keyPassword")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without keystore.properties the release APK stays unsigned, so a debug key never signs a release.
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlin { jvmToolchain(17) }
}
dependencies {
    implementation(project(":core:sdk"))
    implementation(project(":design-system"))
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.work.runtime)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    testImplementation(libs.junit)
}
