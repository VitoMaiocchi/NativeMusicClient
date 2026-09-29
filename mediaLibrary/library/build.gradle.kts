plugins {
    alias(libs.plugins.android.library)
}

// The library logic. Implements the public MediaLibrary purely in terms of the
// two seams, so it never names a protocol or a table.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.mediaLibrary.library"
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
    implementation(project(":interfaces"))
    api(project(":mediaLibrary:interfaces"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
