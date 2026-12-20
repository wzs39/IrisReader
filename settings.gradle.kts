enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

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

rootProject.name = "IrisReader"

include(
    ":app",
    ":core:model",
    ":core:database",
    ":core:datastore",
    ":core:ui",
    ":engine:text",
    ":engine:comic",
    ":engine:pdf",
    ":feature:shelf",
    ":feature:notes",
    ":feature:source",
    ":feature:ai",
)
