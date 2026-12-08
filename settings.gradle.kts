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
        // Xposed API 82, used as a compile-only stub
        maven { url = uri("https://api.xposed.info/") }
    }
}

rootProject.name = "KugouAdCleaner"
include(":app")
