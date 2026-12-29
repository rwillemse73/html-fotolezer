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
        versionCode = 4
        versionName = "0.4-proef"
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}

// Ensure Android dependency/resource preparation tasks complete before Kotlin compilation.
tasks.named("compileDebugKotlin") {
    dependsOn(
        "mergeExtDexDebug",
        "checkDebugDuplicateClasses",
        "desugarDebugFileDependencies",
        "mergeDebugJniLibFolders"
    )
}
