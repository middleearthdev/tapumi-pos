plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "id.tapumi.pos.settings"
    compileSdk = 37
    defaultConfig { minSdk = 28 }
    buildFeatures { compose = true }
}

dependencies {
    api(project(":core:designsystem"))
    api(project(":core:printer-android"))
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
}
