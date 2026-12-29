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
        versionCode = 6
        versionName = "0.6-proef"
    }

    // Use the same Java target as Kotlin (17) to avoid JVM target mismatch.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}
