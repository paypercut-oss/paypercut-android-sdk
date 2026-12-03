import com.android.build.gradle.LibraryExtension

plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
}

// Centralized maven-publish config for every Android library module.
// Each submodule gets:
//   - singleVariant("release") with sources JAR
//   - a MavenPublication named "release" published to GitHub Packages
//   - artifact ID: "checkout-android" for :sdk, "checkout-android-{name}" for others
//
// Override the version at publish time with -Pversion=x.y.z (CI strips the "v" from the tag).
subprojects {
    pluginManager.withPlugin("com.android.library") {
        apply(plugin = "maven-publish")

        extensions.configure<LibraryExtension> {
            publishing {
                singleVariant("release") { withSourcesJar() }
            }
        }

        extensions.configure<PublishingExtension> {
            repositories {
                maven {
                    name = "GitHubPackages"
                    url = uri("https://maven.pkg.github.com/paypercut-oss/paypercut-android-sdk")
                    credentials {
                        username = System.getenv("GITHUB_ACTOR") ?: ""
                        password = System.getenv("GITHUB_TOKEN") ?: ""
                    }
                }
            }
        }

        afterEvaluate {
            extensions.configure<PublishingExtension> {
                publications {
                    create<MavenPublication>("release") {
                        from(components["release"])
                        groupId = "com.paypercut"
                        artifactId = if (project.name == "sdk") {
                            "checkout-android"
                        } else {
                            "checkout-android-${project.name}"
                        }
                        version = project.version.toString()
                    }
                }
            }
        }
    }
}
