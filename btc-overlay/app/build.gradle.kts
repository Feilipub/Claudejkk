import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { id("com.android.application"); kotlin("android") }

android {
    namespace = "btc.overlay"
    compileSdk = 35
    defaultConfig {
        applicationId = "btc.overlay"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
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
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
