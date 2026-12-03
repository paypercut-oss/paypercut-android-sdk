plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.paypercut.checkout"
    compileSdk = 35
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

// Re-exports all internal modules so consumers need only one dependency:
//   implementation("com.paypercut:checkout-android:x.y.z")
dependencies {
    api(project(":core"))
    api(project(":elements"))
    api(project(":ui"))
    api(project(":paymentsheet"))

    testImplementation("junit:junit:4.13.2")
}
