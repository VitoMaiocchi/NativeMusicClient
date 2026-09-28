plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.10"
}

// Implements MediaLibrary. Imports :interfaces and nothing else - the network
// clients below are deliberately unreachable from :imageSource, :player and :ui.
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

    // The offline paths are verified on the JVM against a real Room cache:
    // Robolectric supplies the Context and SQLite without a device.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.lang.invoke=ALL-UNNAMED",
                    "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED",
                    "--add-opens=java.base/java.util.concurrent=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                )
            }
        }
    }
}

dependencies {
    api(project(":interfaces"))

    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ksoup)
    implementation(libs.androidx.paging.runtime.ktx.v336)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

// The integration tests talk to a real server. Credentials are read from Gradle
// properties so nothing secret is ever written into the repository:
//   ./gradlew :mediaLibrary:testDebugUnitTest -Pnd.host=... -Pnd.user=... -Pnd.pass=...
tasks.withType<Test>().configureEach {
    listOf("nd.host", "nd.user", "nd.pass").forEach { key ->
        (project.findProperty(key) as? String)?.let { systemProperty(key, it) }
    }
}
