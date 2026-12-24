pluginManagement { includeBuild("build-logic") }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { mavenCentral() }
}
rootProject.name = "spring-harness"
include("spring-harness-api", "spring-harness-application", "spring-harness-domain", "spring-harness-storage-db")
