pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Navidrome Client"

// :app is the root module - the only one allowed to see every other module.
// Every other module depends on :interfaces and on nothing else, which is what
// makes the architecture rule a compile-time guarantee rather than a convention.
include(":app")
include(":interfaces")
include(":mediaLibrary")
include(":imageSource")
include(":player")
include(":ui")
