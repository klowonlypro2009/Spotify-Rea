plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.spotifyrea.core.playback"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
