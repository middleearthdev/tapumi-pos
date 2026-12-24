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
    ":core:auth",
    ":core:sync",
    ":core:db",
    ":core:money",
    ":core:order",
    ":core:sales",
    ":core:printer",
    ":core:printer-android",
    ":core:designsystem",
    ":feature:onboarding",
    ":feature:staff",
    ":feature:register",
    ":feature:register-counter",
    ":feature:settings",
)
