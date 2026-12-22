pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        maven("https://maven.aliyun.com/repository/central")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepositories(
                maven("https://api.xposed.info/"),
                maven("https://maven.aliyun.com/repository/public")
            )
            filter {
                includeGroup("de.robv.android.xposed")
            }
        }
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        maven("https://maven.aliyun.com/repository/central")
    }
}

rootProject.name = "AntigravityAndroidZh"
include(":app")
