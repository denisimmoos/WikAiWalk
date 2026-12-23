pluginManagement {
    repositories {
        google()
        maven(providers.gradleProperty("mavenCentralMirror"))
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        maven(providers.gradleProperty("mavenCentralMirror"))
        mavenCentral()
    }
}

rootProject.name = "WikAiWalk"

include(":app", ":core")
