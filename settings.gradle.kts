pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "curodav-android"
include(":core:sdk", ":design-system", ":apps:mini", ":apps:plack", ":apps:sound", ":apps:pineart", ":apps:purse", ":apps:feeds", ":apps:captures")
