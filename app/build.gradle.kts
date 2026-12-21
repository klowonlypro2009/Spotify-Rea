plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.spotifyrea.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.spotifyrea.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":core:playback"))
    implementation(libs.androidx.media3.session)
}
