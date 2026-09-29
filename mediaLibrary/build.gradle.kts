plugins {
    alias(libs.plugins.android.library)
}

// The composition root of the mediaLibrary tree. This is the only project in the
// subtree that sees network, database and library; it builds them from the
// credentials, wires them together and hands :app a MediaLibrary. The three
// collaborators are `implementation` dependencies and never appear in a
// signature :app can reach.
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

    implementation(project(":mediaLibrary:interfaces"))
    implementation(project(":mediaLibrary:network"))
    implementation(project(":mediaLibrary:database"))
    implementation(project(":mediaLibrary:library"))

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    // Umbrella tests build the real in-memory cache to drive the library through
    // the database seam; Room itself is otherwise a database-module concern.
    testImplementation(libs.androidx.room.runtime)
}
