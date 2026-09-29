plugins {
    alias(libs.plugins.android.library)
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.10"
}

// The wire layer. Implements RemoteLibrary over Subsonic and Navidrome's native
// REST API; which of the two a call ends up using is not visible past the seam.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.mediaLibrary.network"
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
    implementation(project(":mediaLibrary:interfaces"))

    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ksoup)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// The integration tests talk to a real server. Credentials are read from Gradle
// properties so nothing secret is ever written into the repository:
//   ./gradlew :mediaLibrary:network:testDebugUnitTest -Pnd.host=... -Pnd.user=... -Pnd.pass=...
tasks.withType<Test>().configureEach {
    listOf("nd.host", "nd.user", "nd.pass").forEach { key ->
        (project.findProperty(key) as? String)?.let { systemProperty(key, it) }
    }
}
