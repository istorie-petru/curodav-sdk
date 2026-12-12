plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "org.curodav.design"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlin { jvmToolchain(17) }
}
dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.material3)
    api(libs.compose.icons.extended)
    implementation(libs.activity.compose)
    // The bell (Bell.kt) reads the server's notifications through the SDK, the same in every app.
    implementation(project(":core:sdk"))
    implementation(libs.zxing.embedded)
    // Installs the Compose libraries' own start-up profiles, so a release build is compiled ahead of time on first run.
    implementation(libs.profileinstaller)
    // Home screen widgets in every app share one look, built with Glance.
    api(libs.glance.appwidget)
    api(libs.glance.material3)
    // Covers and pictures from the server load the same way in every app.
    api(libs.coil.compose)
    api(libs.coil.network.okhttp)
    testImplementation(libs.junit)
}
