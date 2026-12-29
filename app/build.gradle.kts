plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "nl.reisblik.viewer"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.reisblik.viewer"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.5-proef"
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}
