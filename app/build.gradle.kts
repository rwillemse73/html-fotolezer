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
        versionCode = 3
        versionName = "0.3-proef"
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}

// Work around Gradle task validation errors reported by the Android/Kotlin
// plugin combination on GitHub Actions. These Android resource/classpath
// preparation tasks must finish before Kotlin compilation reads their outputs.
tasks.named("compileDebugKotlin") {
    dependsOn(
        "mergeExtDexDebug",
        "checkDebugDuplicateClasses",
        "desugarDebugFileDependencies",
        "mergeDebugJniLibFolders"
    )
}
