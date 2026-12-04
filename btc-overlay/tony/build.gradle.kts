import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { id("com.android.application"); kotlin("android") }

// TRADER TONY — the standalone application. It shares only the pure-Kotlin :engine library with BTC Signal:
// no class, screen, service or preference of the other app is used, and neither app needs the other installed.
android {
    namespace = "tony.trader"
    compileSdk = 35
    defaultConfig {
        applicationId = "tony.trader"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"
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
