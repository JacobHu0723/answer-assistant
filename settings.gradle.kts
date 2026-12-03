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

rootProject.name = "answer-assistant"

include(":app")
include(":core:designsystem")
include(":core:data")
include(":core:ai")
include(":core:session")
include(":core:render")
include(":core:capture")
include(":core:overlay")
include(":core:update")
