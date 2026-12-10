pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    // On CI, Maven Central (repo.maven.apache.org) often answers GitHub-hosted runners with
    // HTTP 429 Too Many Requests. Google's official Maven Central mirror serves the same
    // artifacts from a different host, so try it first and keep Maven Central as the fallback.
    // Local builds are unchanged. (pluginManagement can't see settings-level variables,
    // so the check is repeated in dependencyResolutionManagement below.)
    if (System.getenv("CI") == "true") {
      maven("https://maven-central.storage-download.googleapis.com/maven2/") {
        name = "MavenCentralGoogleMirror"
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    if (System.getenv("CI") == "true") {
      maven("https://maven-central.storage-download.googleapis.com/maven2/") {
        name = "MavenCentralGoogleMirror"
      }
    }
    mavenCentral()
  }
}

rootProject.name = "UniTask"

include(":app")
