pluginManagement {
    repositories {
        // Google's Maven Central mirror first: GitHub runners regularly get
        // HTTP 429 from repo.maven.apache.org, which otherwise breaks CI.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "tvhome"
include(":app")
