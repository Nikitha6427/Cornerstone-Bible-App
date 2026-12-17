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

rootProject.name = "Cornerstone"

include(":app")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:scripture")
include(":core:narration")
include(":feature:home")
include(":feature:reader")
include(":feature:search")
include(":feature:library")
include(":feature:plans")
include(":feature:settings")
include(":feature:widgets")
