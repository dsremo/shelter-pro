pluginManagement {
    repositories {
        maven { url = uri("${rootDir}/local-maven") }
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
        maven { url = uri("${rootDir}/local-maven") }
        google()
        mavenCentral()
    }
}

rootProject.name = "ShelterPro"
include(":app")
