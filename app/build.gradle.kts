plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "studio.prepvaani.mobile"
    compileSdk = 35
    defaultConfig {
        applicationId = "studio.prepvaani.mobile"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }
}
dependencies { implementation("com.squareup.retrofit2:retrofit:2.11.0") }
