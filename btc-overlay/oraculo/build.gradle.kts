import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { id("com.android.application"); kotlin("android") }

// ORÁCULO — standalone market-intelligence app: continuous M1 scalping analysis and next-candle prediction for BTCUSDT and gold.
// It shares only the pure-Kotlin :engine library with the other apps of this repository and does not need any of them installed.
// It sends no order and holds no credential.
android {
    namespace = "oraculo.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "oraculo.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "5.3.0"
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

dependencies { implementation(project(":engine")) }
