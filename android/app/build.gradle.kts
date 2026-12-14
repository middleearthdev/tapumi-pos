import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "id.tapumi.pos"
    compileSdk = 37

    defaultConfig {
        applicationId = "id.tapumi.pos"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    // one APK per ABI for direct download; App Bundle once on Play Store (docs/ANDROID.md)
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
            // emulator → laptop; a tablet on the LAN sets pos.apiBaseUrl in local.properties
            val api = localProperties.getProperty("pos.apiBaseUrl") ?: "http://10.0.2.2:8080"
            buildConfigField("String", "API_BASE_URL", "\"$api\"")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"https://api.pos.tapumi.app\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:db"))
    implementation(project(":core:auth"))
    implementation(project(":core:sync"))
    implementation(project(":core:sales"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:staff"))
    implementation(project(":feature:register"))
    implementation(project(":feature:register-counter"))
    implementation(project(":feature:settings"))
    implementation(project(":core:printer-android"))
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
}
