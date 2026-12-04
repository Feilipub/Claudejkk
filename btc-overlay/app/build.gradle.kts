import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { id("com.android.application"); kotlin("android") }

android {
    namespace = "btc.overlay"
    compileSdk = 35
    defaultConfig {
        applicationId = "btc.overlay"
        minSdk = 26
        targetSdk = 35
        versionCode = 30
        versionName = "6.11.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so the CI artifact installs directly (sideload only).
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":engine"))
    // On-device text recognition with the model bundled in the APK (no download, the image never leaves the phone).
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
