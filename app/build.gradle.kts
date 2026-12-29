plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "nl.reisblik.viewer"
    compileSdk = 35
    defaultConfig {
        applicationId = "nl.reisblik.viewer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-proef"
    }
    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.srcDirs(".")
            res.srcDirs("res")
        }
    }
}
dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}
