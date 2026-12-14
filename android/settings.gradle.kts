pluginManagement {
    repositories {
        google()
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

rootProject.name = "TapumiPOS"

include(
    ":app",
    ":core:api",
    ":core:db",
    ":core:money",
    ":core:designsystem",
    ":feature:register",
    ":feature:register-counter",
)
