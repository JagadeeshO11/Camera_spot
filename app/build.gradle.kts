plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.jagadeesh.cameraspot"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.jagadeesh.cameraspot"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
}
