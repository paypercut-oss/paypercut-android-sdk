plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.paypercut.checkout.paymentsheet"
    compileSdk = 35
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    api(project(":core"))
    api(project(":elements"))
    api(project(":ui"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization)
    implementation(libs.play.services.wallet)
    implementation(libs.pay.button)
    implementation(libs.coroutines.play.services)
    implementation(libs.compose.activity)
    implementation("com.basistheory:3ds-android:0.3.1")
    implementation("com.ravelin.threeds2service:threeds2service-sdk:1.4.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
