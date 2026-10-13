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
include(":player")
include(":ui")

// :mediaLibrary is a small tree of its own, with the same rule one level down:
// :mediaLibrary is the only project allowed to see its five subprojects. They
// reach each other only through :mediaLibrary:interfaces, so the split between
// network, database, the media sources and the library logic is enforced by the
// compiler rather than by convention.
include(":mediaLibrary")
include(":mediaLibrary:interfaces")
include(":mediaLibrary:network")
include(":mediaLibrary:database")
include(":mediaLibrary:mediaSources")
include(":mediaLibrary:library")
