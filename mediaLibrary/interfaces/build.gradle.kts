plugins {
    alias(libs.plugins.android.library)
}

// The internal contract layer of the mediaLibrary tree: the domain rows every
// part agrees on, and the two seams (RemoteLibrary, LocalLibrary). It depends on
// no other mediaLibrary subproject, so network, database and library can all see
// it without a cycle - and nothing outside :mediaLibrary can see it at all.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces"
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
    // SortType / SortOrder are the vocabulary the seams speak.
    api(project(":interfaces"))
    api(libs.kotlinx.coroutines.core)
}
