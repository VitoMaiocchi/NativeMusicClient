plugins {
    alias(libs.plugins.android.library)
}

// The contract layer. Depends on no other project module, so every other module
// can depend on it without creating a cycle.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.interfaces"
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
    // PagingData and Flow appear in MediaLibrary's signatures, so they are part of
    // this module's public API and must be exposed to consumers.
    api(libs.androidx.paging.common)
    api(libs.kotlinx.coroutines.core)
}
