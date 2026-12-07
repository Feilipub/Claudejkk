pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "btc-overlay"
include(":engine")
// The Android app is only configured where an Android SDK exists (CI / Android Studio).
if (System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null || file("local.properties").exists()) {
    include(":app")
    include(":tony")
    include(":binario")
    include(":oraculo")
}
