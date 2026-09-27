plugins {
    alias(libs.plugins.android.library)
}

// Implements ImageSource. Wired to MediaLibrary at runtime via the interface
// handed to it by :app - it never imports the :mediaLibrary module.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.imageSource"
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
