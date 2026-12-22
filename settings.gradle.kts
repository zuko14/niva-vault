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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "niva-vault"

include(":crypto")
// The Android app needs the Android SDK. Set -PcryptoOnly=true to build and test
// only the pure-JVM crypto module (useful on machines without an Android SDK).
if (providers.gradleProperty("cryptoOnly").orNull != "true") {
    include(":app")
}
