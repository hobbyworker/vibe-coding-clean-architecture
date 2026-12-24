pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "todo"

// One module per layer. A module sees only the modules its build file lists. Which ones it may list is checked by
// tools/check.py.
include(":domain", ":data", ":presentation", ":app")
