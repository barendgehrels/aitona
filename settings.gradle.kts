rootProject.name = "Aitona"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// Shared by both apps: foundation, the tree view
include(":app:common")

// The viewer: Android, iOS, desktop and web
include(":app:viewer:shared")
include(":app:viewer:androidApp")
include(":app:viewer:desktopApp")
include(":app:viewer:webApp")

// The studio: Android, iOS, desktop and web
include(":app:studio:shared")
include(":app:studio:androidApp")
include(":app:studio:desktopApp")
include(":app:studio:webApp")

// Shared by the apps and the service
include(":core")

// The service: a Kotlin/JS Cloudflare Worker
include(":service")

// The GEDCOM importer (used by the service), and its command-line tool
include(":importer")
include(":cli")
