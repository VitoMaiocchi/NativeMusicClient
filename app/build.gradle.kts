/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val credentials = Properties()
val credentialsFile = rootProject.file("credentials.env")
if (credentialsFile.exists()) {
    credentialsFile.inputStream().use { credentials.load(it) }
}

android {
    namespace = "ch.vitomaiocchi.navidromeclient"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ch.vitomaiocchi.navidromeclient"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "SUBSONIC_URL",
            "\"${credentials.getProperty("SUBSONIC_URL", "")}\"")
        buildConfigField("String", "SUBSONIC_USER",
            "\"${credentials.getProperty("SUBSONIC_USER", "")}\"")
        buildConfigField("String", "SUBSONIC_PASSWORD",
            "\"${credentials.getProperty("SUBSONIC_PASSWORD", "")}\"")
        buildConfigField("boolean", "DUMMY_LIBRARY",
            credentials.getProperty("DUMMY_LIBRARY", "false").trim().toBoolean().toString())
        buildConfigField("boolean", "DUMMY_PLAYER",
            credentials.getProperty("DUMMY_PLAYER", "false").trim().toBoolean().toString())
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":interfaces"))
    implementation(project(":mediaLibrary"))
    implementation(project(":player"))
    implementation(project(":ui"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
}
