/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ch.vitomaiocchi.navidromeclient.mediaLibrary"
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
    implementation(project(":mediaLibrary:interfaces"))
    implementation(project(":mediaLibrary:library"))
    implementation(project(":mediaLibrary:database"))
    implementation(project(":mediaLibrary:mediaSources"))
    implementation(project(":mediaLibrary:network"))
}
