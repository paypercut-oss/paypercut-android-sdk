pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Read local.properties explicitly — providers.gradleProperty() only reads gradle.properties,
// not local.properties. local.properties is the Android-idiomatic place for machine-local secrets.
val localProps = java.util.Properties().apply {
    val f = File(settingsDir, "local.properties")
    if (f.exists()) load(f.inputStream())
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        // 3-D Secure SDK and its engine.
        maven {
            url = uri("https://maven.pkg.github.com/basis-theory/android-threeds")
            credentials {
                username = localProps.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = localProps.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
        }
        maven("https://maven.ravelin.com/public/repositories/threeds2service/")
    }
}

rootProject.name = "paypercut-android-sdk"

include(":core")
include(":elements")
include(":ui")
include(":paymentsheet")
include(":sdk")          // published umbrella — com.paypercut:checkout-android
