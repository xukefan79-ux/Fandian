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
        providers.gradleProperty("roomMirror").orNull?.let { mirror ->
            maven { url = uri(mirror); content { includeGroup("androidx.room") } }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "Fandian"
include(":app")
