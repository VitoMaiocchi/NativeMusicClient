/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Gradle configuration for the queue module: the pure PlayerQueue implementation.
*/

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "ch.vitomaiocchi.navidromeclient.player.queue"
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
    implementation(project(":player:interfaces"))

    testImplementation(libs.junit)
}
