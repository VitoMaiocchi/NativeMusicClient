plugins {
    alias(libs.plugins.android.library)
}

// Implements MediaSources (the source half of MediaLibrary): Coil for cover art,
// and a stream url for audio. Wired to the rest of the library by the
// :mediaLibrary composition root - it never imports :mediaLibrary:network or
// :mediaLibrary:library, only the seam in :mediaLibrary:interfaces.
android {
    namespace = "ch.vitomaiocchi.navidromeclient.mediaSources"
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

    // Verified on the JVM: Robolectric supplies a Context and real Bitmaps.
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
    implementation(project(":mediaLibrary:interfaces"))

    // Coil owns the image caches. The network fetcher auto-registers through
    // coil-network-okhttp, so no OkHttp type appears in this module's code.
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
