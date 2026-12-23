plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.spotifyrea.core.streaming"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }
}

dependencies {
    testImplementation(libs.junit)
}
