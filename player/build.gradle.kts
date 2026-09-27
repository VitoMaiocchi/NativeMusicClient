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
}

dependencies {
    api(project(":interfaces"))
}
