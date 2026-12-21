plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.spotifyrea.core.playback"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    testImplementation(libs.junit)
}
