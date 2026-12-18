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

rootProject.name = "GymApp"
if (System.getenv("ANDROID_HOME") == null && System.getenv("ANDROID_SDK_ROOT") == null) {
    val localProps = file("local.properties")
    val defaultSdk = file("${System.getProperty("user.home")}/Android/Sdk")
    if (!localProps.exists() && defaultSdk.isDirectory) {
        localProps.writeText("sdk.dir=${defaultSdk.absolutePath}\n")
    }
}
include(":core")
if (file("app/build.gradle.kts").exists()) {
    include(":app")
}
