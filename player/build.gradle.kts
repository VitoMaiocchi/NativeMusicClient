plugins {
    alias(libs.plugins.android.library)
}

// Implements Player. Wired to MediaLibrary and ImageSource at runtime via the
// interfaces handed to it by :app - it never imports those modules.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.player"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // Queue and transport policy are verified on the JVM against a fake engine,
    // so no device is needed to know that the queue does the right thing.
}

dependencies {
    api(project(":interfaces"))

    implementation(libs.kotlinx.coroutines.core)
    // The one real engine. It is the only place Media3 is named; everything
    // above it talks to the AudioEngine seam.
    implementation(libs.media3.exoplayer)
    // The MediaSession the system drives (notification / lock-screen / Bluetooth),
    // built by the engine over its ExoPlayer and served by PlayerSessionService.
    implementation(libs.media3.session)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
