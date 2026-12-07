import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { id("com.android.application"); kotlin("android") }

// SINAL 30s — signals for 30-second binary operations, one per 1-minute candle. A standalone application: it shares only the
// pure-Kotlin :engine library with the other apps of this repository. It sends no order and reads no account of any broker.
android {
    namespace = "sinal.binario"
    compileSdk = 35
    defaultConfig {
        applicationId = "sinal.binario"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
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
