plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.spotifyrea.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.spotifyrea.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":core:playback"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:lyrics"))
    implementation(libs.androidx.media3.session)

    testImplementation(libs.junit)
}
