plugins {
    alias(libs.plugins.android.application)
}

// Production signing is opt-in and supplied only through the local/CI environment.
// Never commit a keystore, password, or signing properties file.
val releaseSigningValues = listOf(
    providers.environmentVariable("ANDROID_RELEASE_STORE_FILE").orNull,
    providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").orNull,
    providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").orNull,
    providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").orNull,
)
val hasReleaseSigning = releaseSigningValues.all { !it.isNullOrBlank() }
val hasPartialReleaseSigning = releaseSigningValues.any { !it.isNullOrBlank() } && !hasReleaseSigning
require(!hasPartialReleaseSigning) {
    "Release signing requires ANDROID_RELEASE_STORE_FILE, ANDROID_RELEASE_STORE_PASSWORD, ANDROID_RELEASE_KEY_ALIAS, and ANDROID_RELEASE_KEY_PASSWORD."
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

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseSigningValues[0]!!)
                storePassword = releaseSigningValues[1]
                keyAlias = releaseSigningValues[2]
                keyPassword = releaseSigningValues[3]
            }
        }
    }

    buildTypes {
        getByName("release") {
            // Keep shrinking disabled until release mapping/keep rules are reviewed.
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

dependencies {
    implementation(project(":core:playback"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:streaming"))
    implementation(libs.androidx.media3.session)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
