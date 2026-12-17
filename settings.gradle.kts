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

rootProject.name = "Lexi"
include(
    ":app",
    ":core:common",
    ":core:model",
    ":domain",
    ":data:network",
    ":data:database",
    ":data:repository",
    ":worker",
    ":core:designsystem",
    ":core:presentation",
    ":feature:onboarding",
    ":feature:auth",
    ":feature:home",
    ":feature:search",
    ":feature:dictionary",
    ":feature:learning",
    ":feature:statistics",
    ":feature:profile",
)
