/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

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

include(":app")
include(":interfaces")
include(":player")
include(":player:interfaces")
include(":player:playback")
include(":player:audio")
include(":player:session")
include(":player:store")
include(":ui")

include(":mediaLibrary")
include(":mediaLibrary:interfaces")
include(":mediaLibrary:network")
include(":mediaLibrary:database")
include(":mediaLibrary:mediaSources")
include(":mediaLibrary:library")
